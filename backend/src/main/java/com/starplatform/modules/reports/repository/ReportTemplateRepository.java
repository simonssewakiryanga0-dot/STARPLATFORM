package com.starplatform.modules.reports.repository;

import com.starplatform.modules.reports.entity.ReportTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReportTemplateRepository extends JpaRepository<ReportTemplate, UUID> {
    List<ReportTemplate> findAllByStatusOrderByTemplateNameAsc(String status);
    Optional<ReportTemplate> findByTemplateCodeIgnoreCase(String templateCode);
}
