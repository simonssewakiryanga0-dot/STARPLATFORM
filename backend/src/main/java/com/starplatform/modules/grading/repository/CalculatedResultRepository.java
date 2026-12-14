package com.starplatform.modules.grading.repository;

import com.starplatform.modules.grading.entity.CalculatedResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CalculatedResultRepository extends JpaRepository<CalculatedResult, UUID> {
    Optional<CalculatedResult> findByIdAndInstitutionId(UUID id, UUID institutionId);
    Optional<CalculatedResult> findByEnrollmentIdAndSubjectIdAndAcademicPeriodId(
            UUID enrollmentId, UUID subjectId, UUID academicPeriodId);
    List<CalculatedResult> findAllByInstitutionIdAndEnrollmentIdAndAcademicPeriodId(
            UUID institutionId, UUID enrollmentId, UUID academicPeriodId);
    List<CalculatedResult> findAllByInstitutionIdAndAcademicPeriodId(UUID institutionId, UUID academicPeriodId);
    List<CalculatedResult> findAllByInstitutionIdAndEnrollmentIdInOrderByCalculatedAtDesc(
            UUID institutionId, Collection<UUID> enrollmentIds);
}
