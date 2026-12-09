package com.starplatform.modules.reports;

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
import com.starplatform.modules.reports.repository.ReportTemplateRepository;
import com.starplatform.modules.reports.service.ReportCardPdfGenerator;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportCardServiceTest {

    @Mock private ReportTemplateRepository templateRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private AcademicUnitRepository unitRepository;
    @Mock private AcademicYearRepository yearRepository;
    @Mock private AcademicPeriodRepository periodRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private CalculatedResultRepository calculatedResultRepository;

    private ReportCardService reportCardService;

    @BeforeEach
    void setUp() {
        reportCardService = new ReportCardService(
                templateRepository,
                institutionRepository,
                studentRepository,
                enrollmentRepository,
                unitRepository,
                yearRepository,
                periodRepository,
                subjectRepository,
                calculatedResultRepository,
                new ReportCardPdfGenerator()
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void serviceMethodsDeclareTransactionalBoundaryForRlsAspect() throws Exception {
        Method pdfMethod = ReportCardService.class.getMethod(
                "generateStudentReportCardPdf", StarPrincipal.class, UUID.class, UUID.class, UUID.class
        );
        Transactional tx = pdfMethod.getAnnotation(Transactional.class);
        assertNotNull(tx, "generateStudentReportCardPdf must be @Transactional so RlsTransactionAspect applies RLS context");
        assertTrue(tx.readOnly());
    }

    @Test
    void generatesValidPdfWithStudentIdOnlyForSchoolAdmin() {
        UUID schoolId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID enrollmentId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID yearId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID subjectId = UUID.randomUUID();

        StarPrincipal schoolAdmin = principal(schoolId, false);
        TenantContext.set(schoolId, schoolAdmin.userId(), false);

        stubSchoolStudentGraph(schoolId, studentId, enrollmentId, unitId, yearId, periodId, subjectId, false, true);

        byte[] pdf = reportCardService.generateStudentReportCardPdf(schoolAdmin, studentId);

        assertNotNull(pdf);
        assertTrue(pdf.length > 500);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    @Test
    void deniesSchoolAdminWhenStudentBelongsToAnotherSchool() {
        UUID schoolAId = UUID.randomUUID();
        UUID schoolBStudentId = UUID.randomUUID();
        StarPrincipal schoolAdmin = principal(schoolAId, false);
        TenantContext.set(schoolAId, schoolAdmin.userId(), false);

        when(studentRepository.findByIdAndInstitutionId(schoolBStudentId, schoolAId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                reportCardService.generateStudentReportCardPdf(schoolAdmin, schoolBStudentId));
    }

    @Test
    void superAdminCanGeneratePdfWithStudentIdOnly() {
        UUID schoolId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID enrollmentId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID yearId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID subjectId = UUID.randomUUID();

        StarPrincipal superAdmin = principal(null, true);
        TenantContext.set(null, superAdmin.userId(), true);

        stubSchoolStudentGraph(schoolId, studentId, enrollmentId, unitId, yearId, periodId, subjectId, true, true);

        byte[] pdf = reportCardService.generateStudentReportCardPdf(superAdmin, studentId);

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    private StarPrincipal principal(UUID institutionId, boolean superAdmin) {
        return new StarPrincipal(
                UUID.randomUUID(),
                superAdmin ? "superadmin@starplatform.ug" : "admin@school.ac.ug",
                "Test",
                "User",
                institutionId,
                superAdmin,
                List.of(superAdmin ? "SUPER_ADMIN" : "SCHOOL_ADMIN"),
                List.of("reportcard.generate"),
                UUID.randomUUID()
        );
    }

    private void stubSchoolStudentGraph(
            UUID schoolId, UUID studentId, UUID enrollmentId, UUID unitId,
            UUID yearId, UUID periodId, UUID subjectId, boolean superAdminUnscoped, boolean autoResolve
    ) {
        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", schoolId);
        school.setInstitutionName("Kampala Star Academy");
        school.setDistrict("Kampala");
        school.setCountryCode("UG");
        school.setMotto("Learn Manage Excel");

        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", studentId);
        student.setInstitutionId(schoolId);
        student.setAdmissionNumber("KSA-2026-0001");
        student.setFirstName("Grace");
        student.setLastName("Namukasa");

        Enrollment enrollment = new Enrollment();
        ReflectionTestUtils.setField(enrollment, "id", enrollmentId);
        enrollment.setInstitutionId(schoolId);
        enrollment.setStudentId(studentId);
        enrollment.setAcademicUnitId(unitId);
        enrollment.setAcademicYearId(yearId);
        enrollment.setEnrollmentStatus(Enrollment.Status.ACTIVE);

        AcademicUnit unit = new AcademicUnit();
        ReflectionTestUtils.setField(unit, "id", unitId);
        unit.setUnitName("Senior One");

        AcademicYear year = new AcademicYear();
        ReflectionTestUtils.setField(year, "id", yearId);
        year.setYearName("2026-2027");

        AcademicPeriod period = new AcademicPeriod();
        ReflectionTestUtils.setField(period, "id", periodId);
        period.setPeriodName("Term 1");
        period.setStatus(AcademicPeriod.Status.ACTIVE);

        Subject subject = new Subject();
        ReflectionTestUtils.setField(subject, "id", subjectId);
        subject.setSubjectName("Mathematics");

        CalculatedResult calc = new CalculatedResult();
        calc.setInstitutionId(schoolId);
        calc.setEnrollmentId(enrollmentId);
        calc.setSubjectId(subjectId);
        calc.setAcademicPeriodId(periodId);
        calc.setTotalScore(new BigDecimal("92.00"));
        calc.setGradeLabel("A");
        calc.setRemarks("Distinction");

        if (superAdminUnscoped) {
            when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        } else {
            when(studentRepository.findByIdAndInstitutionId(studentId, schoolId)).thenReturn(Optional.of(student));
        }
        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        if (autoResolve) {
            when(enrollmentRepository.findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(schoolId, studentId))
                    .thenReturn(List.of(enrollment));
            when(periodRepository.findAllByInstitutionIdAndAcademicYearIdOrderByStartDateAsc(schoolId, yearId))
                    .thenReturn(List.of(period));
        } else {
            when(enrollmentRepository.findByIdAndInstitutionId(enrollmentId, schoolId)).thenReturn(Optional.of(enrollment));
            when(periodRepository.findByIdAndInstitutionId(periodId, schoolId)).thenReturn(Optional.of(period));
        }
        when(unitRepository.findByIdAndInstitutionId(unitId, schoolId)).thenReturn(Optional.of(unit));
        when(yearRepository.findByIdAndInstitutionId(yearId, schoolId)).thenReturn(Optional.of(year));
        when(subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(schoolId)).thenReturn(List.of(subject));
        when(calculatedResultRepository.findAllByInstitutionIdAndEnrollmentIdAndAcademicPeriodId(schoolId, enrollmentId, periodId))
                .thenReturn(List.of(calc));
    }
}
