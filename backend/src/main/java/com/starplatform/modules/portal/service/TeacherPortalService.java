package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicYearDto;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSessionDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSummaryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.CreateAttendanceSessionRequest;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceEntry;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.attendance.service.AttendanceService;
import com.starplatform.modules.examinations.dto.ExaminationDtos.ExaminationDto;
import com.starplatform.modules.examinations.entity.Examination;
import com.starplatform.modules.examinations.repository.ExaminationRepository;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentComponentDto;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentResultDto;
import com.starplatform.modules.grading.dto.GradingDtos.EnterMarksRequest;
import com.starplatform.modules.grading.entity.AssessmentComponent;
import com.starplatform.modules.grading.entity.AssessmentResult;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.repository.AssessmentComponentRepository;
import com.starplatform.modules.grading.repository.AssessmentResultRepository;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.grading.service.GradingService;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherAssignmentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherAttendanceSessionItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherClassPerformanceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherCreateAttendanceSessionRequest;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherPortalOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherRosterStudentDto;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeacherDto;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.entity.TeachingAssignment;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.teachers.repository.TeachingAssignmentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * RLS-aware, JWT-derived Teacher Portal service.
 * Resolves the signed-in teacher strictly from StarPrincipal.userId() and scopes
 * all classes, students, attendance sessions, marks entry, and performance data
 * to that teacher's teaching assignments only.
 */
@Service
public class TeacherPortalService {

    private static final BigDecimal PASS_THRESHOLD = new BigDecimal("50");

    private final TeacherRepository teacherRepository;
    private final TeachingAssignmentRepository assignmentRepository;
    private final AcademicYearRepository yearRepository;
    private final AcademicPeriodRepository periodRepository;
    private final AcademicUnitRepository unitRepository;
    private final SubjectRepository subjectRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;
    private final ExaminationRepository examinationRepository;
    private final AssessmentComponentRepository componentRepository;
    private final AssessmentResultRepository assessmentResultRepository;
    private final CalculatedResultRepository calculatedResultRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final AttendanceService attendanceService;
    private final GradingService gradingService;

    public TeacherPortalService(
            TeacherRepository teacherRepository,
            TeachingAssignmentRepository assignmentRepository,
            AcademicYearRepository yearRepository,
            AcademicPeriodRepository periodRepository,
            AcademicUnitRepository unitRepository,
            SubjectRepository subjectRepository,
            EnrollmentRepository enrollmentRepository,
            StudentRepository studentRepository,
            ExaminationRepository examinationRepository,
            AssessmentComponentRepository componentRepository,
            AssessmentResultRepository assessmentResultRepository,
            CalculatedResultRepository calculatedResultRepository,
            AttendanceSessionRepository sessionRepository,
            AttendanceRecordRepository recordRepository,
            AttendanceService attendanceService,
            GradingService gradingService
    ) {
        this.teacherRepository = teacherRepository;
        this.assignmentRepository = assignmentRepository;
        this.yearRepository = yearRepository;
        this.periodRepository = periodRepository;
        this.unitRepository = unitRepository;
        this.subjectRepository = subjectRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.studentRepository = studentRepository;
        this.examinationRepository = examinationRepository;
        this.componentRepository = componentRepository;
        this.assessmentResultRepository = assessmentResultRepository;
        this.calculatedResultRepository = calculatedResultRepository;
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.attendanceService = attendanceService;
        this.gradingService = gradingService;
    }

    @Transactional(readOnly = true)
    public TeacherPortalOverviewDto getOverview(StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Teacher teacher = resolveTeacher(institutionId, principal.userId());

        List<TeachingAssignment> allAssignments = assignmentRepository
                .findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacher.getId());
        List<TeachingAssignment> activeAssignments = allAssignments.stream()
                .filter(a -> a.getStatus() == TeachingAssignment.Status.ACTIVE)
                .toList();

        Map<UUID, AcademicYear> yearMap = yearRepository
                .findAllByInstitutionIdOrderByStartDateDesc(institutionId)
                .stream().collect(Collectors.toMap(AcademicYear::getId, Function.identity()));
        Map<UUID, AcademicPeriod> periodMap = periodRepository
                .findAllByInstitutionIdOrderByStartDateAsc(institutionId)
                .stream().collect(Collectors.toMap(AcademicPeriod::getId, Function.identity()));
        Map<UUID, AcademicUnit> unitMap = unitRepository
                .findAllByInstitutionIdOrderByUnitNameAsc(institutionId)
                .stream().collect(Collectors.toMap(AcademicUnit::getId, Function.identity()));
        Map<UUID, Subject> subjectMap = subjectRepository
                .findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));

        Set<UUID> assignedUnitIds = activeAssignments.stream()
                .map(TeachingAssignment::getAcademicUnitId)
                .collect(Collectors.toCollection(HashSet::new));
        Set<UUID> assignedSubjectIds = activeAssignments.stream()
                .map(TeachingAssignment::getSubjectId)
                .collect(Collectors.toCollection(HashSet::new));
        Set<String> assignedUnitSubjectPairs = activeAssignments.stream()
                .map(a -> pairKey(a.getAcademicUnitId(), a.getSubjectId()))
                .collect(Collectors.toSet());

        // Enrollments strictly for teacher's actively assigned classes
        List<Enrollment> enrollments = assignedUnitIds.isEmpty()
                ? List.of()
                : enrollmentRepository.findAllByInstitutionIdAndAcademicUnitIdInAndEnrollmentStatus(
                        institutionId, assignedUnitIds, Enrollment.Status.ACTIVE);

        Map<UUID, Long> countByUnit = enrollments.stream()
                .collect(Collectors.groupingBy(Enrollment::getAcademicUnitId, Collectors.counting()));

        List<TeacherAssignmentItemDto> assignmentDtos = allAssignments.stream()
                .map(a -> {
                    AcademicUnit u = unitMap.get(a.getAcademicUnitId());
                    Subject s = subjectMap.get(a.getSubjectId());
                    AcademicYear y = yearMap.get(a.getAcademicYearId());
                    AcademicPeriod p = a.getAcademicPeriodId() != null ? periodMap.get(a.getAcademicPeriodId()) : null;
                    return new TeacherAssignmentItemDto(
                            a.getId(),
                            a.getAcademicUnitId(),
                            u != null ? u.getUnitCode() : "-",
                            u != null ? u.getUnitName() : "Class",
                            u != null ? u.getStreamName() : null,
                            a.getSubjectId(),
                            s != null ? s.getSubjectCode() : "-",
                            s != null ? s.getSubjectName() : "Subject",
                            a.getAcademicYearId(),
                            y != null ? y.getYearName() : "-",
                            a.getAcademicPeriodId(),
                            p != null ? p.getPeriodName() : null,
                            a.getStatus().name(),
                            countByUnit.getOrDefault(a.getAcademicUnitId(), 0L),
                            a.getCreatedAt()
                    );
                })
                .toList();

        // Roster strictly for students enrolled in teacher's assigned classes
        Set<UUID> studentIds = enrollments.stream().map(Enrollment::getStudentId).collect(Collectors.toSet());
        Map<UUID, Student> studentMap = studentIds.isEmpty()
                ? Map.of()
                : studentRepository.findAllByInstitutionIdAndIdIn(institutionId, studentIds)
                        .stream().collect(Collectors.toMap(Student::getId, Function.identity()));

        List<TeacherRosterStudentDto> roster = enrollments.stream()
                .map(e -> {
                    Student st = studentMap.get(e.getStudentId());
                    if (st == null) return null;
                    return new TeacherRosterStudentDto(
                            e.getId(),
                            st.getId(),
                            e.getAcademicUnitId(),
                            e.getAcademicYearId(),
                            st.getAdmissionNumber(),
                            st.getFirstName(),
                            st.getLastName(),
                            e.getRollNumber(),
                            st.getStatus().name()
                    );
                })
                .filter(item -> item != null)
                .sorted(Comparator.comparing(TeacherRosterStudentDto::lastName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(TeacherRosterStudentDto::firstName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        // Examinations filtered to teacher's assigned subjects & classes
        List<ExaminationDto> exams = assignedSubjectIds.isEmpty()
                ? List.of()
                : examinationRepository.findAllByInstitutionIdOrderByStartAtDescCreatedAtDesc(institutionId)
                        .stream()
                        .filter(ex -> isExamInTeacherScope(ex, assignedUnitIds, assignedSubjectIds, assignedUnitSubjectPairs))
                        .map(ExaminationDto::from)
                        .toList();

        // Assessment components strictly for teacher's assigned subjects
        List<AssessmentComponent> components = assignedSubjectIds.isEmpty()
                ? List.of()
                : componentRepository.findAllByInstitutionIdAndSubjectIdInOrderByComponentNameAsc(institutionId, assignedSubjectIds);
        List<AssessmentComponentDto> componentDtos = components.stream()
                .map(AssessmentComponentDto::from)
                .toList();
        Set<UUID> allowedComponentIds = components.stream().map(AssessmentComponent::getId).collect(Collectors.toSet());

        // Entered assessment results strictly for teacher's assigned enrollments & components
        Set<UUID> enrollmentIds = enrollments.stream().map(Enrollment::getId).collect(Collectors.toSet());
        Map<UUID, Enrollment> enrollmentMap = enrollments.stream()
                .collect(Collectors.toMap(Enrollment::getId, Function.identity()));

        List<AssessmentResultDto> assessmentResults = (enrollmentIds.isEmpty() || allowedComponentIds.isEmpty())
                ? List.of()
                : assessmentResultRepository.findAllByInstitutionIdAndEnrollmentIdIn(institutionId, enrollmentIds)
                        .stream()
                        .filter(ar -> allowedComponentIds.contains(ar.getAssessmentComponentId()))
                        .map(AssessmentResultDto::from)
                        .toList();

        // Attendance sessions strictly for teacher's assigned classes (and matching assigned subject when subject-scoped)
        List<AttendanceSession> sessions = assignedUnitIds.isEmpty()
                ? List.of()
                : sessionRepository.findAllByInstitutionIdAndAcademicUnitIdInOrderBySessionDateDescCreatedAtDesc(
                        institutionId, assignedUnitIds)
                        .stream()
                        .filter(s -> s.getSubjectId() == null
                                || assignedUnitSubjectPairs.contains(pairKey(s.getAcademicUnitId(), s.getSubjectId())))
                        .toList();
        List<UUID> sessionIds = sessions.stream().map(AttendanceSession::getId).toList();
        Map<UUID, List<AttendanceRecord>> recordsBySession = sessionIds.isEmpty()
                ? Map.of()
                : recordRepository.findAllByInstitutionIdAndAttendanceSessionIdIn(institutionId, sessionIds)
                        .stream().collect(Collectors.groupingBy(AttendanceRecord::getAttendanceSessionId));

        List<TeacherAttendanceSessionItemDto> sessionItems = sessions.stream()
                .map(s -> {
                    List<AttendanceRecord> recs = recordsBySession.getOrDefault(s.getId(), List.of());
                    long total = recs.size();
                    long present = recs.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.PRESENT).count();
                    long absent = recs.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.ABSENT).count();
                    long late = recs.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.LATE).count();
                    long excused = recs.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.EXCUSED).count();
                    AcademicUnit u = unitMap.get(s.getAcademicUnitId());
                    Subject sub = s.getSubjectId() != null ? subjectMap.get(s.getSubjectId()) : null;
                    return new TeacherAttendanceSessionItemDto(
                            s.getId(),
                            s.getAcademicUnitId(),
                            formatUnitLabel(u),
                            s.getAcademicPeriodId(),
                            s.getSubjectId(),
                            sub != null ? sub.getSubjectCode() + " — " + sub.getSubjectName() : "Class Register",
                            s.getSessionDate(),
                            s.getSessionType().name(),
                            s.getStatus().name(),
                            total,
                            present,
                            absent,
                            late,
                            excused,
                            AttendanceService.calculatePercentage(present, total),
                            s.getCreatedAt()
                    );
                })
                .toList();

        // Class performance (CalculatedResults) strictly for teacher's assigned class/subject pairs
        List<CalculatedResult> calcResults = enrollmentIds.isEmpty()
                ? List.of()
                : calculatedResultRepository.findAllByInstitutionIdAndEnrollmentIdInOrderByCalculatedAtDesc(institutionId, enrollmentIds);

        List<TeacherClassPerformanceItemDto> performance = new ArrayList<>();
        for (CalculatedResult cr : calcResults) {
            Enrollment en = enrollmentMap.get(cr.getEnrollmentId());
            if (en == null) continue;
            if (!assignedUnitSubjectPairs.contains(pairKey(en.getAcademicUnitId(), cr.getSubjectId()))) continue;
            Student st = studentMap.get(en.getStudentId());
            AcademicUnit u = unitMap.get(en.getAcademicUnitId());
            Subject sub = subjectMap.get(cr.getSubjectId());
            AcademicPeriod p = periodMap.get(cr.getAcademicPeriodId());
            String passStatus = cr.getTotalScore() != null && cr.getTotalScore().compareTo(PASS_THRESHOLD) >= 0
                    ? "PASSED" : "NEEDS_IMPROVEMENT";
            performance.add(new TeacherClassPerformanceItemDto(
                    cr.getId(),
                    cr.getEnrollmentId(),
                    en.getStudentId(),
                    st != null ? st.getFirstName() + " " + st.getLastName() : "Student",
                    st != null ? st.getAdmissionNumber() : "-",
                    en.getAcademicUnitId(),
                    formatUnitLabel(u),
                    cr.getSubjectId(),
                    sub != null ? sub.getSubjectCode() : "-",
                    sub != null ? sub.getSubjectName() : "Subject",
                    cr.getAcademicPeriodId(),
                    p != null ? p.getPeriodName() : "-",
                    cr.getTotalScore(),
                    cr.getGradeLabel(),
                    cr.getGradePoints(),
                    cr.getRemarks(),
                    passStatus,
                    cr.getCalculationVersion(),
                    cr.getStatus().name(),
                    cr.getCalculatedAt()
            ));
        }

        List<AcademicYearDto> yearDtos = yearMap.values().stream()
                .sorted(Comparator.comparing(AcademicYear::getStartDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(AcademicYearDto::from)
                .toList();
        List<AcademicPeriodDto> periodDtos = periodMap.values().stream()
                .sorted(Comparator.comparing(AcademicPeriod::getStartDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(AcademicPeriodDto::from)
                .toList();

        return new TeacherPortalOverviewDto(
                TeacherDto.from(teacher),
                assignmentDtos,
                yearDtos,
                periodDtos,
                roster,
                exams,
                componentDtos,
                assessmentResults,
                sessionItems,
                performance
        );
    }

    @Transactional
    public AttendanceSessionDto createAttendanceSession(
            StarPrincipal principal,
            TeacherCreateAttendanceSessionRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Teacher teacher = resolveTeacher(institutionId, principal.userId());
        List<TeachingAssignment> activeAssignments = getActiveAssignments(institutionId, teacher.getId());

        boolean unitAllowed = activeAssignments.stream()
                .anyMatch(a -> a.getAcademicUnitId().equals(request.academicUnitId())
                        && (request.subjectId() == null || a.getSubjectId().equals(request.subjectId())));
        if (!unitAllowed) {
            throw new ForbiddenException("You can only record attendance for your assigned classes and subjects.");
        }

        return attendanceService.createSession(
                institutionId,
                new CreateAttendanceSessionRequest(
                        request.academicUnitId(),
                        request.academicPeriodId(),
                        request.subjectId(),
                        teacher.getId(),
                        request.sessionDate(),
                        request.sessionType()
                ),
                principal.userId()
        );
    }

    @Transactional
    public AttendanceSummaryDto submitAttendanceRecords(
            StarPrincipal principal,
            UUID sessionId,
            SubmitAttendanceBatchRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Teacher teacher = resolveTeacher(institutionId, principal.userId());
        AttendanceSession session = requireAssignedSession(institutionId, teacher.getId(), sessionId);

        Set<UUID> enrolledStudentIds = enrollmentRepository
                .findAllByInstitutionIdAndAcademicUnitIdAndEnrollmentStatus(
                        institutionId, session.getAcademicUnitId(), Enrollment.Status.ACTIVE)
                .stream().map(Enrollment::getStudentId).collect(Collectors.toSet());

        for (StudentAttendanceEntry entry : request.entries()) {
            if (!enrolledStudentIds.contains(entry.studentId())) {
                throw new ForbiddenException("Cannot record attendance for a student not actively enrolled in this assigned class.");
            }
        }

        return attendanceService.submitRecords(institutionId, sessionId, request, principal.userId());
    }

    @Transactional(readOnly = true)
    public AttendanceSummaryDto getAttendanceSessionSummary(StarPrincipal principal, UUID sessionId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Teacher teacher = resolveTeacher(institutionId, principal.userId());
        requireAssignedSession(institutionId, teacher.getId(), sessionId);
        return attendanceService.getSessionSummary(institutionId, sessionId);
    }

    @Transactional
    public AssessmentResultDto enterMarks(StarPrincipal principal, EnterMarksRequest request) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Teacher teacher = resolveTeacher(institutionId, principal.userId());

        Enrollment enrollment = enrollmentRepository.findByIdAndInstitutionId(request.enrollmentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "Student enrollment not found in this school"));
        AssessmentComponent component = componentRepository.findByIdAndInstitutionId(request.assessmentComponentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("COMPONENT_NOT_FOUND", "Assessment component not found"));

        boolean assigned = getActiveAssignments(institutionId, teacher.getId()).stream()
                .anyMatch(a -> a.getAcademicUnitId().equals(enrollment.getAcademicUnitId())
                        && a.getSubjectId().equals(component.getSubjectId()));
        if (!assigned) {
            throw new ForbiddenException("You can only enter marks for classes and subjects actively assigned to you.");
        }

        return gradingService.enterMarks(institutionId, request, principal.userId());
    }

    private Teacher resolveTeacher(UUID institutionId, UUID userId) {
        return teacherRepository.findByUserIdAndInstitutionId(userId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "TEACHER_PROFILE_NOT_LINKED",
                        "No teacher profile is linked to your account in this school. Please contact your School Administrator."
                ));
    }

    private List<TeachingAssignment> getActiveAssignments(UUID institutionId, UUID teacherId) {
        return assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId)
                .stream().filter(a -> a.getStatus() == TeachingAssignment.Status.ACTIVE).toList();
    }

    private AttendanceSession requireAssignedSession(UUID institutionId, UUID teacherId, UUID sessionId) {
        AttendanceSession session = sessionRepository.findByIdAndInstitutionId(sessionId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ATTENDANCE_SESSION_NOT_FOUND", "Attendance session not found"));
        boolean allowed = getActiveAssignments(institutionId, teacherId).stream()
                .anyMatch(a -> a.getAcademicUnitId().equals(session.getAcademicUnitId())
                        && (session.getSubjectId() == null || a.getSubjectId().equals(session.getSubjectId())));
        if (!allowed) {
            throw new ForbiddenException("You do not have access to attendance sessions outside your assigned classes and subjects.");
        }
        return session;
    }

    private static boolean isExamInTeacherScope(
            Examination exam,
            Set<UUID> assignedUnitIds,
            Set<UUID> assignedSubjectIds,
            Set<String> assignedPairs
    ) {
        if (exam.getAcademicUnitId() != null) {
            return assignedPairs.contains(pairKey(exam.getAcademicUnitId(), exam.getSubjectId()));
        }
        return assignedSubjectIds.contains(exam.getSubjectId()) && !assignedUnitIds.isEmpty();
    }

    private static String pairKey(UUID unitId, UUID subjectId) {
        return unitId + "::" + subjectId;
    }

    private static String formatUnitLabel(AcademicUnit u) {
        if (u == null) return "Assigned Class";
        String stream = u.getStreamName() != null && !u.getStreamName().isBlank() ? " (" + u.getStreamName() + ")" : "";
        return u.getUnitCode() + " — " + u.getUnitName() + stream;
    }
}
