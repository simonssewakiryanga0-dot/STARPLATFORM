package com.starplatform.modules.teachers.repository;

import com.starplatform.modules.teachers.entity.TeachingAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeachingAssignmentRepository extends JpaRepository<TeachingAssignment, UUID> {
    List<TeachingAssignment> findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(UUID institutionId, UUID teacherId);
    List<TeachingAssignment> findAllByInstitutionIdAndStatusOrderByCreatedAtDesc(UUID institutionId, TeachingAssignment.Status status);
    Optional<TeachingAssignment> findByIdAndInstitutionId(UUID id, UUID institutionId);
    boolean existsByInstitutionIdAndTeacherIdAndAcademicUnitIdAndSubjectIdAndAcademicYearIdAndStatus(
            UUID institutionId, UUID teacherId, UUID academicUnitId, UUID subjectId, UUID academicYearId, TeachingAssignment.Status status);
}
