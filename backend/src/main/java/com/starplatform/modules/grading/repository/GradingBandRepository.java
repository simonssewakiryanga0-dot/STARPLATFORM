package com.starplatform.modules.grading.repository;

import com.starplatform.modules.grading.entity.GradingBand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GradingBandRepository extends JpaRepository<GradingBand, UUID> {
    List<GradingBand> findAllByGradingSchemeIdOrderByMinimumPercentageDesc(UUID gradingSchemeId);
}
