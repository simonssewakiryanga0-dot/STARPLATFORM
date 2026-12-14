package com.starplatform.modules.grading.repository;

import com.starplatform.modules.grading.entity.AssessmentResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentResultRepository extends JpaRepository<AssessmentResult, UUID> {
    Optional<AssessmentResult> findByIdAndInstitutionId(UUID id, UUID institutionId);
    Optional<AssessmentResult> findByEnrollmentIdAndAssessmentComponentId(UUID enrollmentId, UUID assessmentComponentId);
    List<AssessmentResult> findAllByInstitutionIdAndEnrollmentIdAndAssessmentComponentIdIn(
            UUID institutionId, UUID enrollmentId, List<UUID> componentIds);
    List<AssessmentResult> findAllByInstitutionIdAndEnrollmentIdIn(
            UUID institutionId, Collection<UUID> enrollmentIds);
}
