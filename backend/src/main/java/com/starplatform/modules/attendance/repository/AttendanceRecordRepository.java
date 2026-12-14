package com.starplatform.modules.attendance.repository;

import com.starplatform.modules.attendance.entity.AttendanceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, UUID> {
    List<AttendanceRecord> findAllByInstitutionIdAndAttendanceSessionId(UUID institutionId, UUID attendanceSessionId);
    List<AttendanceRecord> findAllByInstitutionIdAndAttendanceSessionIdIn(UUID institutionId, Collection<UUID> attendanceSessionIds);
    Optional<AttendanceRecord> findByAttendanceSessionIdAndStudentId(UUID attendanceSessionId, UUID studentId);
    List<AttendanceRecord> findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(UUID institutionId, UUID studentId);
}
