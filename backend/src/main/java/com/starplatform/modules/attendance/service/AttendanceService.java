package com.starplatform.modules.attendance.service;

import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceRecordDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSessionDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSummaryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.CreateAttendanceSessionRequest;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceEntry;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceHistoryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Attendance session creation, bulk register capture (upsert-safe against duplicates),
 * and attendance percentage reporting.
 */
@Service
public class AttendanceService {

    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final AcademicUnitRepository academicUnitRepository;
    private final StudentRepository studentRepository;

    public AttendanceService(
            AttendanceSessionRepository sessionRepository,
            AttendanceRecordRepository recordRepository,
            AcademicUnitRepository academicUnitRepository,
            StudentRepository studentRepository
    ) {
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.academicUnitRepository = academicUnitRepository;
        this.studentRepository = studentRepository;
    }

    @Transactional
    public AttendanceSessionDto createSession(UUID institutionId, CreateAttendanceSessionRequest req, UUID actorUserId) {
        academicUnitRepository.findByIdAndInstitutionId(req.academicUnitId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_UNIT_NOT_FOUND", "Class/unit not found in this school"));

        AttendanceSession session = new AttendanceSession();
        session.setInstitutionId(institutionId);
        session.setAcademicUnitId(req.academicUnitId());
        session.setAcademicPeriodId(req.academicPeriodId());
        session.setSubjectId(req.subjectId());
        session.setTeacherId(req.teacherId());
        session.setSessionDate(req.sessionDate());
        session.setSessionType(req.sessionType() != null ? req.sessionType() : AttendanceSession.SessionType.CLASS);
        session.setStatus(AttendanceSession.Status.OPEN);
        session.setCreatedBy(actorUserId);
        return AttendanceSessionDto.from(sessionRepository.save(session));
    }

    @Transactional(readOnly = true)
    public List<AttendanceSessionDto> listSessions(UUID institutionId, LocalDate date) {
        List<AttendanceSession> sessions = date != null
                ? sessionRepository.findAllByInstitutionIdAndSessionDateOrderByCreatedAtDesc(institutionId, date)
                : sessionRepository.findAllByInstitutionIdOrderBySessionDateDescCreatedAtDesc(institutionId);
        return sessions.stream().map(AttendanceSessionDto::from).toList();
    }

    @Transactional
    public AttendanceSummaryDto submitRecords(
            UUID institutionId, UUID sessionId, SubmitAttendanceBatchRequest req, UUID actorUserId
    ) {
        AttendanceSession session = sessionRepository.findByIdAndInstitutionId(sessionId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ATTENDANCE_SESSION_NOT_FOUND", "Attendance session not found"));

        for (StudentAttendanceEntry entry : req.entries()) {
            studentRepository.findByIdAndInstitutionId(entry.studentId(), institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student does not belong to this school: " + entry.studentId()));

            // DBR08: Upsert existing record for (session, student) so retries never duplicate attendance rows
            AttendanceRecord record = recordRepository.findByAttendanceSessionIdAndStudentId(sessionId, entry.studentId())
                    .orElseGet(() -> {
                        AttendanceRecord created = new AttendanceRecord();
                        created.setInstitutionId(institutionId);
                        created.setAttendanceSessionId(sessionId);
                        created.setStudentId(entry.studentId());
                        return created;
                    });
            record.setAttendanceStatus(entry.status());
            record.setRemarks(entry.remarks());
            record.setRecordedBy(actorUserId);
            record.setRecordedAt(Instant.now());
            recordRepository.save(record);
        }

        if (req.markSessionCompleted()) {
            session.setStatus(AttendanceSession.Status.COMPLETED);
            sessionRepository.save(session);
        }

        return getSessionSummary(institutionId, sessionId);
    }

    @Transactional(readOnly = true)
    public AttendanceSummaryDto getSessionSummary(UUID institutionId, UUID sessionId) {
        sessionRepository.findByIdAndInstitutionId(sessionId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ATTENDANCE_SESSION_NOT_FOUND", "Attendance session not found"));

        List<AttendanceRecord> records = recordRepository.findAllByInstitutionIdAndAttendanceSessionId(institutionId, sessionId);
        long total = records.size();
        long present = countByStatus(records, AttendanceRecord.AttendanceStatus.PRESENT);
        long absent = countByStatus(records, AttendanceRecord.AttendanceStatus.ABSENT);
        long late = countByStatus(records, AttendanceRecord.AttendanceStatus.LATE);
        long excused = countByStatus(records, AttendanceRecord.AttendanceStatus.EXCUSED);

        return new AttendanceSummaryDto(
                sessionId,
                total,
                present,
                absent,
                late,
                excused,
                calculatePercentage(present, total),
                records.stream().map(AttendanceRecordDto::from).toList()
        );
    }

    @Transactional(readOnly = true)
    public StudentAttendanceHistoryDto getStudentAttendance(UUID institutionId, UUID studentId) {
        studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));

        List<AttendanceRecord> records = recordRepository.findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(institutionId, studentId);
        long total = records.size();
        long present = countByStatus(records, AttendanceRecord.AttendanceStatus.PRESENT);
        long absent = countByStatus(records, AttendanceRecord.AttendanceStatus.ABSENT);
        long late = countByStatus(records, AttendanceRecord.AttendanceStatus.LATE);
        long excused = countByStatus(records, AttendanceRecord.AttendanceStatus.EXCUSED);

        return new StudentAttendanceHistoryDto(
                studentId,
                total,
                present,
                absent,
                late,
                excused,
                calculatePercentage(present, total),
                records.stream().map(AttendanceRecordDto::from).toList()
        );
    }

    private long countByStatus(List<AttendanceRecord> records, AttendanceRecord.AttendanceStatus status) {
        return records.stream().filter(r -> r.getAttendanceStatus() == status).count();
    }

    public static BigDecimal calculatePercentage(long numerator, long denominator) {
        if (denominator <= 0) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP);
    }
}
