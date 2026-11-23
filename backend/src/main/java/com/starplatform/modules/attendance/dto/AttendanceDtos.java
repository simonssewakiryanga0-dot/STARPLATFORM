package com.starplatform.modules.attendance.dto;

import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AttendanceDtos {

    private AttendanceDtos() {
    }

    public record CreateAttendanceSessionRequest(
            @NotNull UUID academicUnitId,
            UUID academicPeriodId,
            UUID subjectId,
            UUID teacherId,
            @NotNull LocalDate sessionDate,
            AttendanceSession.SessionType sessionType
    ) {
    }

    public record AttendanceSessionDto(
            UUID id,
            UUID academicUnitId,
            UUID academicPeriodId,
            UUID subjectId,
            UUID teacherId,
            LocalDate sessionDate,
            String sessionType,
            String status,
            Instant createdAt
    ) {
        public static AttendanceSessionDto from(AttendanceSession s) {
            return new AttendanceSessionDto(
                    s.getId(), s.getAcademicUnitId(), s.getAcademicPeriodId(), s.getSubjectId(),
                    s.getTeacherId(), s.getSessionDate(), s.getSessionType().name(), s.getStatus().name(), s.getCreatedAt()
            );
        }
    }

    public record StudentAttendanceEntry(
            @NotNull UUID studentId,
            @NotNull AttendanceRecord.AttendanceStatus status,
            String remarks
    ) {
    }

    public record SubmitAttendanceBatchRequest(
            @NotEmpty(message = "At least one student attendance entry is required")
            @Valid List<StudentAttendanceEntry> entries,
            boolean markSessionCompleted
    ) {
    }

    public record AttendanceRecordDto(
            UUID id,
            UUID sessionId,
            UUID studentId,
            String status,
            String remarks,
            Instant recordedAt
    ) {
        public static AttendanceRecordDto from(AttendanceRecord r) {
            return new AttendanceRecordDto(
                    r.getId(), r.getAttendanceSessionId(), r.getStudentId(),
                    r.getAttendanceStatus().name(), r.getRemarks(), r.getRecordedAt()
            );
        }
    }

    public record AttendanceSummaryDto(
            UUID sessionId,
            long totalStudents,
            long presentCount,
            long absentCount,
            long lateCount,
            long excusedCount,
            BigDecimal attendancePercentage,
            List<AttendanceRecordDto> records
    ) {
    }

    public record StudentAttendanceHistoryDto(
            UUID studentId,
            long totalSessions,
            long presentCount,
            long absentCount,
            long lateCount,
            long excusedCount,
            BigDecimal attendancePercentage,
            List<AttendanceRecordDto> records
    ) {
    }
}
