package com.starplatform.modules.grading.repository;

import com.starplatform.modules.grading.entity.GradingScheme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GradingSchemeRepository extends JpaRepository<GradingScheme, UUID> {
    List<GradingScheme> findAllByInstitutionIdOrderByCreatedAtDesc(UUID institutionId);
    Optional<GradingScheme> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
