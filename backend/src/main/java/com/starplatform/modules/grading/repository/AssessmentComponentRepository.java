package com.starplatform.modules.grading.repository;

import com.starplatform.modules.grading.entity.AssessmentComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentComponentRepository extends JpaRepository<AssessmentComponent, UUID> {
    List<AssessmentComponent> findAllByInstitutionIdAndSubjectIdAndAcademicPeriodId(
            UUID institutionId, UUID subjectId, UUID academicPeriodId);
    List<AssessmentComponent> findAllByInstitutionIdAndSubjectIdInOrderByComponentNameAsc(
            UUID institutionId, Collection<UUID> subjectIds);
    Optional<AssessmentComponent> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
