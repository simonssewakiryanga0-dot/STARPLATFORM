package com.starplatform.modules.attendance.repository;

import com.starplatform.modules.attendance.entity.AttendanceSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, UUID> {
    List<AttendanceSession> findAllByInstitutionIdOrderBySessionDateDescCreatedAtDesc(UUID institutionId);
    List<AttendanceSession> findAllByInstitutionIdAndSessionDateOrderByCreatedAtDesc(UUID institutionId, LocalDate sessionDate);
    List<AttendanceSession> findAllByInstitutionIdAndAcademicUnitIdInOrderBySessionDateDescCreatedAtDesc(
            UUID institutionId, Collection<UUID> academicUnitIds);
    List<AttendanceSession> findAllByInstitutionIdAndIdIn(UUID institutionId, Collection<UUID> ids);
    Optional<AttendanceSession> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
