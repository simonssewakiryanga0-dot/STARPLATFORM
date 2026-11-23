package com.starplatform.modules.reports.repository;

import com.starplatform.modules.reports.entity.GeneratedReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GeneratedReportRepository extends JpaRepository<GeneratedReport, UUID> {
    Optional<GeneratedReport> findByIdAndInstitutionId(UUID id, UUID institutionId);
    List<GeneratedReport> findAllByInstitutionIdAndStudentIdOrderByGeneratedAtDesc(UUID institutionId, UUID studentId);
}
