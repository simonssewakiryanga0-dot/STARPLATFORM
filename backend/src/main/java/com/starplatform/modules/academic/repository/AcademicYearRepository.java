package com.starplatform.modules.academic.repository;

import com.starplatform.modules.academic.entity.AcademicYear;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AcademicYearRepository extends JpaRepository<AcademicYear, UUID> {
    List<AcademicYear> findAllByInstitutionIdOrderByStartDateDesc(UUID institutionId);
    Optional<AcademicYear> findByIdAndInstitutionId(UUID id, UUID institutionId);
    boolean existsByInstitutionIdAndYearNameIgnoreCase(UUID institutionId, String yearName);
}
