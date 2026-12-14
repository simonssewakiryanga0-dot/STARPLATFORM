package com.starplatform.modules.portal;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceEntry;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.attendance.service.AttendanceService;
import com.starplatform.modules.examinations.repository.ExaminationRepository;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.grading.dto.GradingDtos.EnterMarksRequest;
import com.starplatform.modules.grading.entity.AssessmentComponent;
import com.starplatform.modules.grading.repository.AssessmentComponentRepository;
import com.starplatform.modules.grading.repository.AssessmentResultRepository;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.grading.service.GradingService;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPortalOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherCreateAttendanceSessionRequest;
import com.starplatform.modules.portal.service.StudentPortalService;
import com.starplatform.modules.portal.service.TeacherPortalService;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.entity.TeachingAssignment;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.teachers.repository.TeachingAssignmentRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortalServiceTest {

    @Mock private TeacherRepository teacherRepository;
    @Mock private TeachingAssignmentRepository assignmentRepository;
    @Mock private AcademicYearRepository yearRepository;
    @Mock private AcademicPeriodRepository periodRepository;
    @Mock private AcademicUnitRepository unitRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private ExaminationRepository examinationRepository;
    @Mock private AssessmentComponentRepository componentRepository;
    @Mock private AssessmentResultRepository assessmentResultRepository;
    @Mock private CalculatedResultRepository calculatedResultRepository;
    @Mock private AttendanceSessionRepository sessionRepository;
    @Mock private AttendanceRecordRepository recordRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private GradingService gradingService;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository paymentRepository;
    @Mock private BookBorrowingRepository borrowingRepository;
    @Mock private LibraryResourceRepository resourceRepository;
    @Mock private ReportCardService reportCardService;
    @Mock private FinanceService financeService;

    private TeacherPortalService teacherPortalService;
    private StudentPortalService studentPortalService;

    private UUID institutionId;
    private UUID teacherUserId;
    private UUID teacherId;
    private UUID studentUserId;
    private UUID studentId;
    private UUID assignedUnitId;
    private UUID unassignedUnitId;
    private UUID assignedSubjectId;
    private UUID unassignedSubjectId;
    private StarPrincipal teacherPrincipal;
    private StarPrincipal studentPrincipal;

    @BeforeEach
    void setUp() {
        teacherPortalService = new TeacherPortalService(
                teacherRepository, assignmentRepository, yearRepository, periodRepository,
                unitRepository, subjectRepository, enrollmentRepository, studentRepository,
                examinationRepository, componentRepository, assessmentResultRepository,
                calculatedResultRepository, sessionRepository, recordRepository,
                attendanceService, gradingService
        );
        studentPortalService = new StudentPortalService(
                studentRepository, enrollmentRepository, yearRepository, periodRepository,
                unitRepository, subjectRepository, calculatedResultRepository,
                recordRepository, sessionRepository, invoiceRepository, paymentRepository,
                borrowingRepository, resourceRepository, reportCardService, financeService
        );

        institutionId = UUID.randomUUID();
        teacherUserId = UUID.randomUUID();
        teacherId = UUID.randomUUID();
        studentUserId = UUID.randomUUID();
        studentId = UUID.randomUUID();
        assignedUnitId = UUID.randomUUID();
        unassignedUnitId = UUID.randomUUID();
        assignedSubjectId = UUID.randomUUID();
        unassignedSubjectId = UUID.randomUUID();

        teacherPrincipal = new StarPrincipal(
                teacherUserId, "teacher@school.ug", "Daniel", "Kato",
                institutionId, false, List.of("TEACHER"),
                List.of("student.read", "attendance.record", "marks.enter"), UUID.randomUUID()
        );
        studentPrincipal = new StarPrincipal(
                studentUserId, "student@school.ug", "Joseph", "Kiggundu",
                institutionId, false, List.of("STUDENT"),
                List.of("library.read"), UUID.randomUUID()
        );
    }

    @Test
    void teacherCannotCreateAttendanceForUnassignedClass() throws Exception {
        Teacher teacher = buildTeacher(teacherId, institutionId, teacherUserId);
        TeachingAssignment assignment = buildAssignment(institutionId, teacherId, assignedUnitId, assignedSubjectId);

        when(teacherRepository.findByUserIdAndInstitutionId(teacherUserId, institutionId)).thenReturn(Optional.of(teacher));
        when(assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId))
                .thenReturn(List.of(assignment));

        TeacherCreateAttendanceSessionRequest req = new TeacherCreateAttendanceSessionRequest(
                unassignedUnitId, null, null, LocalDate.now(), AttendanceSession.SessionType.CLASS
        );

        assertThrows(ForbiddenException.class, () -> teacherPortalService.createAttendanceSession(teacherPrincipal, req));
    }

    @Test
    void teacherCannotEnterMarksForUnassignedSubject() throws Exception {
        Teacher teacher = buildTeacher(teacherId, institutionId, teacherUserId);
        TeachingAssignment assignment = buildAssignment(institutionId, teacherId, assignedUnitId, assignedSubjectId);

        UUID enrollmentId = UUID.randomUUID();
        Enrollment enrollment = new Enrollment();
        setId(enrollment, enrollmentId);
        enrollment.setInstitutionId(institutionId);
        enrollment.setStudentId(studentId);
        enrollment.setAcademicUnitId(assignedUnitId);

        UUID componentId = UUID.randomUUID();
        AssessmentComponent component = new AssessmentComponent();
        setId(component, componentId);
        component.setInstitutionId(institutionId);
        component.setSubjectId(unassignedSubjectId);
        component.setMaximumMarks(new BigDecimal("100"));

        when(teacherRepository.findByUserIdAndInstitutionId(teacherUserId, institutionId)).thenReturn(Optional.of(teacher));
        when(enrollmentRepository.findByIdAndInstitutionId(enrollmentId, institutionId)).thenReturn(Optional.of(enrollment));
        when(componentRepository.findByIdAndInstitutionId(componentId, institutionId)).thenReturn(Optional.of(component));
        when(assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId))
                .thenReturn(List.of(assignment));

        EnterMarksRequest req = new EnterMarksRequest(enrollmentId, componentId, null, new BigDecimal("80"), "Good");
        assertThrows(ForbiddenException.class, () -> teacherPortalService.enterMarks(teacherPrincipal, req));
    }

    @Test
    void teacherCannotSubmitAttendanceForStudentOutsideAssignedClass() throws Exception {
        Teacher teacher = buildTeacher(teacherId, institutionId, teacherUserId);
        TeachingAssignment assignment = buildAssignment(institutionId, teacherId, assignedUnitId, assignedSubjectId);

        UUID sessionId = UUID.randomUUID();
        AttendanceSession session = new AttendanceSession();
        setId(session, sessionId);
        session.setInstitutionId(institutionId);
        session.setAcademicUnitId(assignedUnitId);

        Enrollment enrolledInClass = new Enrollment();
        enrolledInClass.setStudentId(studentId);
        enrolledInClass.setAcademicUnitId(assignedUnitId);

        when(teacherRepository.findByUserIdAndInstitutionId(teacherUserId, institutionId)).thenReturn(Optional.of(teacher));
        when(sessionRepository.findByIdAndInstitutionId(sessionId, institutionId)).thenReturn(Optional.of(session));
        when(assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId))
                .thenReturn(List.of(assignment));
        when(enrollmentRepository.findAllByInstitutionIdAndAcademicUnitIdAndEnrollmentStatus(
                institutionId, assignedUnitId, Enrollment.Status.ACTIVE)).thenReturn(List.of(enrolledInClass));

        UUID outsiderStudentId = UUID.randomUUID();
        SubmitAttendanceBatchRequest req = new SubmitAttendanceBatchRequest(
                List.of(new StudentAttendanceEntry(outsiderStudentId, AttendanceRecord.AttendanceStatus.PRESENT, null)),
                true
        );

        assertThrows(ForbiddenException.class, () -> teacherPortalService.submitAttendanceRecords(teacherPrincipal, sessionId, req));
    }

    @Test
    void teacherCannotAccessAnotherTeachersSubjectSessionInSameClass() throws Exception {
        Teacher teacher = buildTeacher(teacherId, institutionId, teacherUserId);
        TeachingAssignment assignment = buildAssignment(institutionId, teacherId, assignedUnitId, assignedSubjectId);

        UUID otherSubjectSessionId = UUID.randomUUID();
        AttendanceSession otherSubjectSession = new AttendanceSession();
        setId(otherSubjectSession, otherSubjectSessionId);
        otherSubjectSession.setInstitutionId(institutionId);
        otherSubjectSession.setAcademicUnitId(assignedUnitId);
        otherSubjectSession.setSubjectId(unassignedSubjectId);

        when(teacherRepository.findByUserIdAndInstitutionId(teacherUserId, institutionId)).thenReturn(Optional.of(teacher));
        when(sessionRepository.findByIdAndInstitutionId(otherSubjectSessionId, institutionId))
                .thenReturn(Optional.of(otherSubjectSession));
        when(assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId))
                .thenReturn(List.of(assignment));

        assertThrows(ForbiddenException.class,
                () -> teacherPortalService.getAttendanceSessionSummary(teacherPrincipal, otherSubjectSessionId));
    }

    @Test
    void unlinkedTeacherUserReceivesNotFoundWithoutDataLeak() {
        when(teacherRepository.findByUserIdAndInstitutionId(teacherUserId, institutionId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> teacherPortalService.getOverview(teacherPrincipal));
    }

    @Test
    void studentCannotDownloadAnotherStudentsFeeReceipt() throws Exception {
        Student student = buildStudent(studentId, institutionId, studentUserId, "KSA-2026-0004");
        UUID otherStudentId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        StudentPayment otherPayment = new StudentPayment();
        setId(otherPayment, paymentId);
        otherPayment.setInstitutionId(institutionId);
        otherPayment.setStudentId(otherStudentId);
        otherPayment.setReceiptNumber("FP-2026-00099");

        when(studentRepository.findByUserIdAndInstitutionId(studentUserId, institutionId)).thenReturn(Optional.of(student));
        when(paymentRepository.findByIdAndInstitutionId(paymentId, institutionId)).thenReturn(Optional.of(otherPayment));

        assertThrows(ForbiddenException.class,
                () -> studentPortalService.generateOwnPaymentReceiptPdf(studentPrincipal, paymentId));
    }

    @Test
    void studentDownloadsOwnReportCardUsingJwtDerivedStudentIdOnly() throws Exception {
        Student student = buildStudent(studentId, institutionId, studentUserId, "KSA-2026-0004");
        byte[] pdfBytes = "%PDF-1.4\nMockReport".getBytes();

        when(studentRepository.findByUserIdAndInstitutionId(studentUserId, institutionId)).thenReturn(Optional.of(student));
        when(reportCardService.generateStudentReportCardPdf(eq(studentPrincipal), eq(studentId), any(), any()))
                .thenReturn(pdfBytes);

        StudentPortalService.GeneratedDocument doc = studentPortalService.generateOwnReportCardPdf(studentPrincipal, null, null);
        assertArrayEquals(pdfBytes, doc.content());
        assertEquals("report-card-KSA-2026-0004.pdf", doc.filename());
        verify(reportCardService).generateStudentReportCardPdf(studentPrincipal, studentId, null, null);
    }

    @Test
    void studentOverviewComputesBalancesAndOverdueLibraryLoans() throws Exception {
        Student student = buildStudent(studentId, institutionId, studentUserId, "KSA-2026-0004");

        StudentInvoice inv = new StudentInvoice();
        setId(inv, UUID.randomUUID());
        inv.setInstitutionId(institutionId);
        inv.setStudentId(studentId);
        inv.setInvoiceNumber("INV-2026-00001");
        inv.setFeeCategory("Tuition");
        inv.setTotalAmount(new BigDecimal("500000.00"));
        inv.setAmountPaid(new BigDecimal("200000.00"));
        inv.setDueDate(LocalDate.now().minusDays(5));
        inv.setStatus(StudentInvoice.Status.PARTIAL);

        UUID resId = UUID.randomUUID();
        LibraryResource res = new LibraryResource();
        setId(res, resId);
        res.setInstitutionId(institutionId);
        res.setTitle("Physics Book 1");
        res.setResourceType(LibraryResource.ResourceType.PHYSICAL_BOOK);
        res.setStatus("ACTIVE");

        BookBorrowing overdueLoan = new BookBorrowing();
        setId(overdueLoan, UUID.randomUUID());
        overdueLoan.setInstitutionId(institutionId);
        overdueLoan.setStudentId(studentId);
        overdueLoan.setResourceId(resId);
        overdueLoan.setIssueDate(LocalDate.now().minusDays(14));
        overdueLoan.setDueDate(LocalDate.now().minusDays(3));
        overdueLoan.setFineAmount(new BigDecimal("3000.00"));
        overdueLoan.setStatus(BookBorrowing.Status.ISSUED);

        when(studentRepository.findByUserIdAndInstitutionId(studentUserId, institutionId)).thenReturn(Optional.of(student));
        when(yearRepository.findAllByInstitutionIdOrderByStartDateDesc(institutionId)).thenReturn(List.of());
        when(periodRepository.findAllByInstitutionIdOrderByStartDateAsc(institutionId)).thenReturn(List.of());
        when(unitRepository.findAllByInstitutionIdOrderByUnitNameAsc(institutionId)).thenReturn(List.of());
        when(subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)).thenReturn(List.of());
        when(enrollmentRepository.findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(institutionId, studentId))
                .thenReturn(List.of());
        when(recordRepository.findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(institutionId, studentId))
                .thenReturn(List.of());
        when(invoiceRepository.findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(institutionId, studentId))
                .thenReturn(List.of(inv));
        when(paymentRepository.findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(institutionId, studentId))
                .thenReturn(List.of());
        when(resourceRepository.findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(institutionId, "ACTIVE"))
                .thenReturn(List.of(res));
        when(borrowingRepository.findAllByInstitutionIdAndStudentIdOrderByIssueDateDescCreatedAtDesc(institutionId, studentId))
                .thenReturn(List.of(overdueLoan));

        StudentPortalOverviewDto overview = studentPortalService.getOverview(studentPrincipal);

        assertEquals(new BigDecimal("300000.00"), overview.finance().totalBalance());
        assertTrue(overview.finance().invoices().get(0).overdue());
        assertEquals(1L, overview.library().activeLoansCount());
        assertEquals(1L, overview.library().overdueLoansCount());
        assertEquals(3L, overview.library().borrowings().get(0).overdueDays());
    }

    @Test
    void unlinkedStudentUserReceivesNotFoundWithoutDataLeak() {
        when(studentRepository.findByUserIdAndInstitutionId(studentUserId, institutionId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> studentPortalService.getOverview(studentPrincipal));
    }

    private Teacher buildTeacher(UUID id, UUID instId, UUID uid) throws Exception {
        Teacher t = new Teacher();
        setId(t, id);
        t.setInstitutionId(instId);
        t.setUserId(uid);
        t.setStaffNumber("KSA-TEA-001");
        t.setFirstName("Daniel");
        t.setLastName("Kato");
        return t;
    }

    private TeachingAssignment buildAssignment(UUID instId, UUID tId, UUID uId, UUID sId) throws Exception {
        TeachingAssignment ta = new TeachingAssignment();
        setId(ta, UUID.randomUUID());
        ta.setInstitutionId(instId);
        ta.setTeacherId(tId);
        ta.setAcademicUnitId(uId);
        ta.setSubjectId(sId);
        ta.setAcademicYearId(UUID.randomUUID());
        ta.setStatus(TeachingAssignment.Status.ACTIVE);
        return ta;
    }

    private Student buildStudent(UUID id, UUID instId, UUID uid, String admissionNo) throws Exception {
        Student s = new Student();
        setId(s, id);
        s.setInstitutionId(instId);
        s.setUserId(uid);
        s.setAdmissionNumber(admissionNo);
        s.setFirstName("Joseph");
        s.setLastName("Kiggundu");
        return s;
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Class<?> cls = entity.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entity, id);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException("id field not found on " + entity.getClass().getName());
    }
}
