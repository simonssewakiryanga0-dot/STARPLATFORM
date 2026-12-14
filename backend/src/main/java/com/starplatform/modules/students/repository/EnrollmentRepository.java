package com.starplatform.modules.students.repository;

import com.starplatform.modules.students.entity.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {
    List<Enrollment> findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(UUID institutionId, UUID studentId);
    Optional<Enrollment> findByIdAndInstitutionId(UUID id, UUID institutionId);
    boolean existsByInstitutionIdAndStudentIdAndAcademicYearIdAndEnrollmentStatus(
            UUID institutionId, UUID studentId, UUID academicYearId, Enrollment.Status status);
    List<Enrollment> findAllByInstitutionIdAndAcademicUnitIdAndEnrollmentStatus(
            UUID institutionId, UUID academicUnitId, Enrollment.Status status);
    List<Enrollment> findAllByInstitutionIdAndAcademicUnitIdInAndEnrollmentStatus(
            UUID institutionId, Collection<UUID> academicUnitIds, Enrollment.Status status);
}
