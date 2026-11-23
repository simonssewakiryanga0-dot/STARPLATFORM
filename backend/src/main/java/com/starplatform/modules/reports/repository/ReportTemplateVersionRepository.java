package com.starplatform.modules.reports.repository;

import com.starplatform.modules.reports.entity.ReportTemplateVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ReportTemplateVersionRepository extends JpaRepository<ReportTemplateVersion, UUID> {
    Optional<ReportTemplateVersion> findFirstByTemplateIdOrderByVersionNumberDesc(UUID templateId);
}
