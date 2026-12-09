package com.starplatform.modules.reports.service;

import com.starplatform.common.exception.ResourceNotFoundException;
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
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantContext;
import com.starplatform.security.TenantGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * RLS-aware transactional service for report card templates and official PDF report card generation.
 * All repository queries run inside a @Transactional(readOnly = true) boundary inside
 * com.starplatform.modules.. so RlsTransactionAspect applies PostgreSQL session variables
 * (app.current_institution_id, app.current_user_id, app.is_super_admin) BEFORE any SQL executes.
 */
@Service
public class ReportCardService {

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

    public ReportCardService(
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

    @Transactional(readOnly = true)
    public List<ReportTemplate> listPublishedTemplates() {
        return templateRepository.findAllByStatusOrderByTemplateNameAsc("PUBLISHED");
    }

    /**
     * Generates an official PDF Student Report Card resolving the student's active enrollment
     * and active academic period automatically inside an RLS-scoped read-only transaction.
     */
    @Transactional(readOnly = true)
    public byte[] generateStudentReportCardPdf(StarPrincipal principal, UUID studentId) {
        return generateStudentReportCardPdf(principal, studentId, null, null);
    }

    /**
     * Generates an official PDF Student Report Card inside a single RLS-scoped read-only transaction.
     * Supports both studentId-only calls (resolving active enrollment & period automatically) and
     * explicit enrollmentId / academicPeriodId selection.
     */
    @Transactional(readOnly = true)
    public byte[] generateStudentReportCardPdf(
            StarPrincipal principal,
            UUID studentId,
            UUID enrollmentId,
            UUID academicPeriodId
    ) {
        boolean isSuperAdmin = principal != null && principal.superAdmin();
        UUID scopedInstitutionId = isSuperAdmin
                ? TenantContext.getInstitutionId()
                : TenantGuard.requireInstitutionId(principal);

        Student student;
        UUID institutionId;
        if (scopedInstitutionId != null) {
            institutionId = scopedInstitutionId;
            student = studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));
        } else if (isSuperAdmin) {
            student = studentRepository.findById(studentId)
                    .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));
            institutionId = student.getInstitutionId();
        } else {
            throw new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found");
        }

        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));

        Enrollment enrollment = resolveEnrollment(institutionId, student.getId(), enrollmentId);
        AcademicPeriod period = resolveAcademicPeriod(institutionId, enrollment.getAcademicYearId(), academicPeriodId);

        String className = unitRepository.findByIdAndInstitutionId(enrollment.getAcademicUnitId(), institutionId)
                .map(AcademicUnit::getUnitName).orElse("-");
        String yearName = yearRepository.findByIdAndInstitutionId(enrollment.getAcademicYearId(), institutionId)
                .map(AcademicYear::getYearName).orElse("-");

        Map<UUID, String> subjectNames = subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                .stream().collect(Collectors.toMap(Subject::getId, Subject::getSubjectName));

        List<CalculatedResult> results = calculatedResultRepository
                .findAllByInstitutionIdAndEnrollmentIdAndAcademicPeriodId(institutionId, enrollment.getId(), period.getId());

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

        String location = school.getDistrict() != null
                ? school.getDistrict() + ", " + school.getCountryCode()
                : school.getCountryCode();

        return pdfGenerator.generatePdf(new ReportCardPdfGenerator.ReportCardData(
                school.getInstitutionName(),
                location,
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
    }

    private Enrollment resolveEnrollment(UUID institutionId, UUID studentId, UUID enrollmentId) {
        if (enrollmentId != null) {
            Enrollment explicit = enrollmentRepository.findByIdAndInstitutionId(enrollmentId, institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "Enrollment not found"));
            if (!studentId.equals(explicit.getStudentId())) {
                throw new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "Enrollment does not belong to this student");
            }
            return explicit;
        }
        List<Enrollment> enrollments = enrollmentRepository
                .findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(institutionId, studentId);
        return enrollments.stream()
                .filter(e -> e.getEnrollmentStatus() == Enrollment.Status.ACTIVE)
                .findFirst()
                .or(() -> enrollments.stream().findFirst())
                .orElseThrow(() -> new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "No active enrollment found for this student"));
    }

    private AcademicPeriod resolveAcademicPeriod(UUID institutionId, UUID academicYearId, UUID academicPeriodId) {
        if (academicPeriodId != null) {
            return periodRepository.findByIdAndInstitutionId(academicPeriodId, institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_PERIOD_NOT_FOUND", "Academic period not found"));
        }
        List<AcademicPeriod> yearPeriods = periodRepository
                .findAllByInstitutionIdAndAcademicYearIdOrderByStartDateAsc(institutionId, academicYearId);
        List<AcademicPeriod> candidates = !yearPeriods.isEmpty()
                ? yearPeriods
                : periodRepository.findAllByInstitutionIdOrderByStartDateAsc(institutionId);
        return candidates.stream()
                .filter(p -> p.getStatus() == AcademicPeriod.Status.ACTIVE)
                .findFirst()
                .or(() -> candidates.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(candidates.get(candidates.size() - 1)))
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_PERIOD_NOT_FOUND", "No academic period configured for this school"));
    }
}
