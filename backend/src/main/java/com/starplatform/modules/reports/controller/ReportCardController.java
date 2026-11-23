package com.starplatform.modules.reports.controller;

import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.reports.entity.ReportTemplate;
import com.starplatform.modules.reports.repository.ReportTemplateRepository;
import com.starplatform.modules.reports.service.ReportCardPdfGenerator;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Report card template catalog and live PDF report card download (STAR-API-001 Section 15).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Report Cards", description = "Super Admin report templates and official PDF report card generation")
public class ReportCardController {

    private final ReportTemplateRepository templateRepository;
    private final InstitutionRepository institutionRepository;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AcademicUnitRepository unitRepository;
    private final AcademicYearRepository yearRepository;
    private final AcademicPeriodRepository periodRepository;
    private final SubjectRepository subjectRepository;
    private final CalculatedResultRepository calculatedResultRepository;
    private final ReportCardPdfGenerator pdfGenerator;

    public ReportCardController(
            ReportTemplateRepository templateRepository,
            InstitutionRepository institutionRepository,
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicUnitRepository unitRepository,
            AcademicYearRepository yearRepository,
            AcademicPeriodRepository periodRepository,
            SubjectRepository subjectRepository,
            CalculatedResultRepository calculatedResultRepository,
            ReportCardPdfGenerator pdfGenerator
    ) {
        this.templateRepository = templateRepository;
        this.institutionRepository = institutionRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.unitRepository = unitRepository;
        this.yearRepository = yearRepository;
        this.periodRepository = periodRepository;
        this.subjectRepository = subjectRepository;
        this.calculatedResultRepository = calculatedResultRepository;
        this.pdfGenerator = pdfGenerator;
    }

    @GetMapping("/report-templates")
    @Operation(summary = "List published Super Admin report-card templates")
    public ResponseEntity<ApiResponse<List<ReportTemplate>>> listTemplates() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Report card templates retrieved",
                templateRepository.findAllByStatusOrderByTemplateNameAsc("PUBLISHED")
        ));
    }

    @GetMapping(value = "/reports/students/{studentId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('reportcard.generate')")
    @Operation(summary = "Generate and download official PDF Student Report Card")
    public ResponseEntity<byte[]> downloadStudentReportCardPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId,
            @RequestParam UUID enrollmentId,
            @RequestParam UUID academicPeriodId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);

        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        Student student = studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));
        Enrollment enrollment = enrollmentRepository.findByIdAndInstitutionId(enrollmentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "Enrollment not found"));
        AcademicPeriod period = periodRepository.findByIdAndInstitutionId(academicPeriodId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_PERIOD_NOT_FOUND", "Academic period not found"));

        String className = unitRepository.findByIdAndInstitutionId(enrollment.getAcademicUnitId(), institutionId)
                .map(AcademicUnit::getUnitName).orElse("-");
        String yearName = yearRepository.findByIdAndInstitutionId(enrollment.getAcademicYearId(), institutionId)
                .map(AcademicYear::getYearName).orElse("-");

        Map<UUID, String> subjectNames = subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                .stream().collect(Collectors.toMap(Subject::getId, Subject::getSubjectName));

        List<CalculatedResult> results = calculatedResultRepository
                .findAllByInstitutionIdAndEnrollmentIdAndAcademicPeriodId(institutionId, enrollmentId, academicPeriodId);

        List<ReportCardPdfGenerator.SubjectLine> lines = results.stream()
                .map(r -> new ReportCardPdfGenerator.SubjectLine(
                        subjectNames.getOrDefault(r.getSubjectId(), "Subject"),
                        r.getTotalScore(),
                        r.getGradeLabel(),
                        r.getRemarks()
                ))
                .toList();

        BigDecimal average = lines.isEmpty()
                ? BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP)
                : lines.stream().map(ReportCardPdfGenerator.SubjectLine::totalScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(lines.size()), 1, RoundingMode.HALF_UP);

        String overallGrade = average.compareTo(new BigDecimal("80")) >= 0 ? "A"
                : average.compareTo(new BigDecimal("70")) >= 0 ? "B"
                : average.compareTo(new BigDecimal("60")) >= 0 ? "C"
                : average.compareTo(new BigDecimal("50")) >= 0 ? "D" : "F";
        String passStatus = average.compareTo(new BigDecimal("50")) >= 0 ? "Passed" : "Needs Improvement";

        byte[] pdf = pdfGenerator.generatePdf(new ReportCardPdfGenerator.ReportCardData(
                school.getInstitutionName(),
                school.getDistrict() != null ? school.getDistrict() + ", " + school.getCountryCode() : school.getCountryCode(),
                school.getMotto(),
                student.getFirstName() + " " + student.getLastName(),
                student.getAdmissionNumber(),
                className,
                yearName,
                period.getPeriodName(),
                average,
                overallGrade,
                passStatus,
                lines
        ));

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"report-card-" + student.getAdmissionNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }
}
