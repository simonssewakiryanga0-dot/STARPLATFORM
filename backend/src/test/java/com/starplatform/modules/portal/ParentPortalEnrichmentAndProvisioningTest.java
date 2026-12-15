package com.starplatform.modules.portal;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.portal.controller.ParentPortalController;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentLinkedStudentDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPortalOverviewDto;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.portal.service.ParentAccountProvisioningService;
import com.starplatform.modules.portal.service.ParentPortalService;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.JwtAuthenticationFilter;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ParentPortalController.class)
@Import({
        SecurityConfig.class,
        CorsProperties.class,
        JwtProperties.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        RequestIdFilter.class,
        GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class ParentPortalEnrichmentAndProvisioningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ParentPortalService parentPortalServiceMock;

    @Test
    void linkedParentDownloadsReportCardPdfAndUnlinkedOrCrossTenantParentIsBlocked() throws Exception {
        UUID schoolA = UUID.randomUUID();
        UUID schoolB = UUID.randomUUID();
        UUID parentUserId = UUID.randomUUID();
        UUID linkedChildId = UUID.randomUUID();
        UUID unlinkedChildId = UUID.randomUUID();

        StarPrincipal parentPrincipal = new StarPrincipal(
                parentUserId, "parent@schoola.ug", "Grace", "Namono",
                schoolA, false, List.of("PARENT"), List.of("parent.portal.read"), UUID.randomUUID()
        );
        String token = jwtService.generateAccessToken(parentPrincipal);

        // 1. Linked child report card PDF succeeds (200 OK, application/pdf, attachment)
        when(parentPortalServiceMock.generateLinkedChildReportCardPdf(any(), eq(linkedChildId), any(), any()))
                .thenReturn(new ParentPortalService.GeneratedReceipt("%PDF-1.4\nreport".getBytes(), "report-card-KSA-001.pdf"));

        mockMvc.perform(get("/api/v1/portal/parent/me/children/" + linkedChildId + "/report-card/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"report-card-KSA-001.pdf\""));

        // 2. Unlinked student report card PDF is rejected with 403 Forbidden
        when(parentPortalServiceMock.generateLinkedChildReportCardPdf(any(), eq(unlinkedChildId), any(), any()))
                .thenThrow(new ForbiddenException("You are not authorized to access records for this student"));

        mockMvc.perform(get("/api/v1/portal/parent/me/children/" + unlinkedChildId + "/report-card/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // 3. Cross-tenant forged X-Institution-ID header is rejected with 403 CROSS_TENANT_ACCESS_DENIED
        mockMvc.perform(get("/api/v1/portal/parent/me/children/" + linkedChildId + "/report-card/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, schoolB.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));
    }

    @Test
    void enrichedOverviewPopulatesLinkedChildResultsAttendanceLibraryAndGeneratesReportCardPdf() {
        ParentStudentLinkRepository linkRepo = mock(ParentStudentLinkRepository.class);
        InstitutionRepository instRepo = mock(InstitutionRepository.class);
        StudentRepository studentRepo = mock(StudentRepository.class);
        EnrollmentRepository enrollRepo = mock(EnrollmentRepository.class);
        AcademicUnitRepository unitRepo = mock(AcademicUnitRepository.class);
        AcademicYearRepository yearRepo = mock(AcademicYearRepository.class);
        StudentInvoiceRepository invRepo = mock(StudentInvoiceRepository.class);
        StudentPaymentRepository payRepo = mock(StudentPaymentRepository.class);
        FinanceService financeSvc = mock(FinanceService.class);
        LocalFileStorageService storageSvc = mock(LocalFileStorageService.class);
        AuditService auditSvc = mock(AuditService.class);
        AcademicPeriodRepository periodRepo = mock(AcademicPeriodRepository.class);
        SubjectRepository subjectRepo = mock(SubjectRepository.class);
        CalculatedResultRepository calcRepo = mock(CalculatedResultRepository.class);
        AttendanceRecordRepository attRecRepo = mock(AttendanceRecordRepository.class);
        AttendanceSessionRepository attSessRepo = mock(AttendanceSessionRepository.class);
        BookBorrowingRepository borrowRepo = mock(BookBorrowingRepository.class);
        LibraryResourceRepository resRepo = mock(LibraryResourceRepository.class);
        ReportCardService reportSvc = mock(ReportCardService.class);

        ParentPortalService svc = new ParentPortalService(
                linkRepo, instRepo, studentRepo, enrollRepo, unitRepo, yearRepo,
                invRepo, payRepo, financeSvc, storageSvc, auditSvc,
                periodRepo, subjectRepo, calcRepo, attRecRepo, attSessRepo, borrowRepo, resRepo, reportSvc
        );

        UUID schoolId = UUID.randomUUID();
        UUID parentUserId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID enrollmentId = UUID.randomUUID();
        UUID yearId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID subjectId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();

        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", schoolId);
        school.setInstitutionCode("TTJS");
        school.setInstitutionName("T & T Junior School");
        school.setInstitutionType(Institution.InstitutionType.PRIMARY);
        school.setEmail("info@ttjs.ac.ug");

        ParentStudentLink link = new ParentStudentLink();
        link.setInstitutionId(schoolId);
        link.setParentUserId(parentUserId);
        link.setStudentId(studentId);
        link.setRelationship("MOTHER");

        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", studentId);
        student.setInstitutionId(schoolId);
        student.setAdmissionNumber("TTJS-2026-001");
        student.setFirstName("Grace");
        student.setLastName("Nankinga");

        AcademicYear year = new AcademicYear();
        ReflectionTestUtils.setField(year, "id", yearId);
        year.setYearName("2026");

        AcademicPeriod period = new AcademicPeriod();
        ReflectionTestUtils.setField(period, "id", periodId);
        period.setAcademicYearId(yearId);
        period.setPeriodName("Term 1");

        AcademicUnit unit = new AcademicUnit();
        ReflectionTestUtils.setField(unit, "id", unitId);
        unit.setUnitCode("P5-A");
        unit.setUnitName("Primary Five");
        unit.setStreamName("A");

        Subject subject = new Subject();
        ReflectionTestUtils.setField(subject, "id", subjectId);
        subject.setSubjectCode("MTH");
        subject.setSubjectName("Mathematics");

        Enrollment enrollment = new Enrollment();
        ReflectionTestUtils.setField(enrollment, "id", enrollmentId);
        enrollment.setInstitutionId(schoolId);
        enrollment.setStudentId(studentId);
        enrollment.setAcademicYearId(yearId);
        enrollment.setAcademicUnitId(unitId);
        enrollment.setEnrollmentStatus(Enrollment.Status.ACTIVE);
        enrollment.setRollNumber("01");

        CalculatedResult result = new CalculatedResult();
        ReflectionTestUtils.setField(result, "id", UUID.randomUUID());
        result.setInstitutionId(schoolId);
        result.setEnrollmentId(enrollmentId);
        result.setSubjectId(subjectId);
        result.setAcademicPeriodId(periodId);
        result.setTotalScore(new BigDecimal("92.0"));
        result.setGradeLabel("A");
        result.setRemarks("Excellent");
        result.setStatus(CalculatedResult.Status.PUBLISHED);
        result.setCalculatedAt(Instant.now());

        AttendanceSession session = new AttendanceSession();
        ReflectionTestUtils.setField(session, "id", sessionId);
        session.setInstitutionId(schoolId);
        session.setAcademicUnitId(unitId);
        session.setSessionDate(LocalDate.of(2026, 3, 10));
        session.setSessionType(AttendanceSession.SessionType.CLASS);

        AttendanceRecord attRec = new AttendanceRecord();
        ReflectionTestUtils.setField(attRec, "id", UUID.randomUUID());
        attRec.setInstitutionId(schoolId);
        attRec.setAttendanceSessionId(sessionId);
        attRec.setStudentId(studentId);
        attRec.setAttendanceStatus(AttendanceRecord.AttendanceStatus.PRESENT);
        attRec.setRemarks("Punctual");
        attRec.setRecordedAt(Instant.now());

        LibraryResource book = new LibraryResource();
        ReflectionTestUtils.setField(book, "id", resourceId);
        book.setTitle("Clean Code");
        book.setAuthor("Robert C. Martin");
        book.setResourceType(LibraryResource.ResourceType.PHYSICAL_BOOK);

        BookBorrowing borrowing = new BookBorrowing();
        ReflectionTestUtils.setField(borrowing, "id", UUID.randomUUID());
        borrowing.setInstitutionId(schoolId);
        borrowing.setStudentId(studentId);
        borrowing.setResourceId(resourceId);
        borrowing.setIssueDate(LocalDate.now().minusDays(3));
        borrowing.setDueDate(LocalDate.now().plusDays(10));
        borrowing.setStatus(BookBorrowing.Status.ISSUED);
        borrowing.setFineAmount(BigDecimal.ZERO);

        when(instRepo.findById(schoolId)).thenReturn(Optional.of(school));
        when(linkRepo.findAllByInstitutionIdAndParentUserIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
                schoolId, parentUserId, ParentStudentLink.Status.ACTIVE)).thenReturn(List.of(link));
        when(unitRepo.findAllByInstitutionIdOrderByUnitNameAsc(schoolId)).thenReturn(List.of(unit));
        when(yearRepo.findAllByInstitutionIdOrderByStartDateDesc(schoolId)).thenReturn(List.of(year));
        when(periodRepo.findAllByInstitutionIdOrderByStartDateAsc(schoolId)).thenReturn(List.of(period));
        when(subjectRepo.findAllByInstitutionIdOrderBySubjectNameAsc(schoolId)).thenReturn(List.of(subject));
        when(resRepo.findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(schoolId, "ACTIVE")).thenReturn(List.of(book));
        when(studentRepo.findByIdAndInstitutionId(studentId, schoolId)).thenReturn(Optional.of(student));
        when(enrollRepo.findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(schoolId, studentId)).thenReturn(List.of(enrollment));
        when(invRepo.findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(schoolId, studentId)).thenReturn(List.of());
        when(payRepo.findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(schoolId, studentId)).thenReturn(List.of());
        when(calcRepo.findAllByInstitutionIdAndEnrollmentIdInOrderByCalculatedAtDesc(schoolId, List.of(enrollmentId))).thenReturn(List.of(result));
        when(attRecRepo.findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(schoolId, studentId)).thenReturn(List.of(attRec));
        when(attSessRepo.findAllByInstitutionIdAndIdIn(schoolId, Set.of(sessionId))).thenReturn(List.of(session));
        when(borrowRepo.findAllByInstitutionIdAndStudentIdOrderByIssueDateDescCreatedAtDesc(schoolId, studentId)).thenReturn(List.of(borrowing));

        StarPrincipal parentPrincipal = new StarPrincipal(
                parentUserId, "parent@ttjs.ac.ug", "Simon", "Parent",
                schoolId, false, List.of("PARENT"), List.of("parent.portal.read"), UUID.randomUUID()
        );

        ParentPortalOverviewDto overview = svc.getOverview(parentPrincipal);
        assertThat(overview.children()).hasSize(1);
        ParentLinkedStudentDto child = overview.children().get(0);
        assertThat(child.enrollments()).hasSize(1);
        assertThat(child.academicPeriods()).hasSize(1);
        assertThat(child.results()).hasSize(1);
        assertThat(child.results().get(0).subjectName()).isEqualTo("Mathematics");
        assertThat(child.results().get(0).totalScore()).isEqualByComparingTo("92.0");
        assertThat(child.attendance().totalSessions()).isEqualTo(1);
        assertThat(child.attendance().presentCount()).isEqualTo(1);
        assertThat(child.attendance().attendancePercentage()).isEqualByComparingTo("100.0");
        assertThat(child.library().activeLoansCount()).isEqualTo(1);
        assertThat(child.library().borrowings().get(0).resourceTitle()).isEqualTo("Clean Code");

        // Linked report card PDF delegates cleanly to ReportCardService
        when(linkRepo.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(reportSvc.generateStudentReportCardPdf(parentPrincipal, studentId, enrollmentId, periodId))
                .thenReturn("%PDF-1.4".getBytes());

        ParentPortalService.GeneratedReceipt rcPdf =
                svc.generateLinkedChildReportCardPdf(parentPrincipal, studentId, enrollmentId, periodId);
        assertThat(rcPdf.filename()).isEqualTo("report-card-TTJS-2026-001.pdf");
        assertThat(rcPdf.content()).isNotEmpty();

        // Unlinked child throws ForbiddenException
        UUID otherStudentId = UUID.randomUUID();
        when(linkRepo.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, otherStudentId, ParentStudentLink.Status.ACTIVE)).thenReturn(false);
        assertThatThrownBy(() -> svc.generateLinkedChildReportCardPdf(parentPrincipal, otherStudentId, null, null))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void schoolAdminCanProvisionAndLinkNewParentAccountToOwnSchoolStudent() {
        StudentRepository studentRepo = mock(StudentRepository.class);
        InstitutionRepository instRepo = mock(InstitutionRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        InstitutionMembershipRepository memRepo = mock(InstitutionMembershipRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        MembershipRoleRepository memRoleRepo = mock(MembershipRoleRepository.class);
        ParentStudentLinkRepository linkRepo = mock(ParentStudentLinkRepository.class);
        AuditService auditSvc = mock(AuditService.class);

        ParentAccountProvisioningService svc = new ParentAccountProvisioningService(
                studentRepo, instRepo, userRepo, memRepo, roleRepo, memRoleRepo, linkRepo,
                new BCryptPasswordEncoder(), auditSvc
        );

        UUID schoolId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", studentId);
        student.setInstitutionId(schoolId);
        student.setAdmissionNumber("TTJS-2026-010");

        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", schoolId);
        school.setInstitutionCode("TTJS");

        Role parentRole = new Role();
        ReflectionTestUtils.setField(parentRole, "id", UUID.randomUUID());
        parentRole.setRoleName("PARENT");

        when(studentRepo.findByIdAndInstitutionId(studentId, schoolId)).thenReturn(Optional.of(student));
        when(instRepo.findById(schoolId)).thenReturn(Optional.of(school));
        when(roleRepo.findByRoleName("PARENT")).thenReturn(Optional.of(parentRole));
        when(userRepo.findByEmailIgnoreCase("grace.parent@ttjs.ac.ug")).thenReturn(Optional.empty());
        when(userRepo.existsByUsernameIgnoreCase(any())).thenReturn(false);
        when(userRepo.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", UUID.randomUUID());
            return u;
        });
        when(memRepo.findByUserIdAndInstitutionIdWithInstitution(any(), eq(schoolId))).thenReturn(Optional.empty());
        when(memRepo.save(any(InstitutionMembership.class))).thenAnswer(inv -> {
            InstitutionMembership m = inv.getArgument(0);
            ReflectionTestUtils.setField(m, "id", UUID.randomUUID());
            return m;
        });
        when(memRoleRepo.findAllWithRoleAndPermissionsByMembershipId(any())).thenReturn(List.of());
        when(memRoleRepo.save(any(MembershipRole.class))).thenAnswer(inv -> inv.getArgument(0));
        when(linkRepo.findByInstitutionIdAndParentUserIdAndStudentId(eq(schoolId), any(), eq(studentId)))
                .thenReturn(Optional.empty());
        when(linkRepo.save(any(ParentStudentLink.class))).thenAnswer(inv -> {
            ParentStudentLink l = inv.getArgument(0);
            ReflectionTestUtils.setField(l, "id", UUID.randomUUID());
            return l;
        });

        var linked = svc.provisionOrLinkParent(
                schoolId,
                studentId,
                new ParentAccountProvisioningService.LinkParentRequest(
                        "Grace Namono", "grace.parent@ttjs.ac.ug", "+256772111222", "MOTHER", true, null
                ),
                adminId
        );

        assertThat(linked.newlyProvisionedAccount()).isTrue();
        assertThat(linked.temporaryPassword()).isNotBlank().hasSizeGreaterThanOrEqualTo(8);
        assertThat(linked.email()).isEqualTo("grace.parent@ttjs.ac.ug");
        assertThat(linked.relationship()).isEqualTo("MOTHER");
    }
}
