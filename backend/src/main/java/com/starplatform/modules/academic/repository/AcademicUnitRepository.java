package com.starplatform.modules.academic.repository;

import com.starplatform.modules.academic.entity.AcademicUnit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AcademicUnitRepository extends JpaRepository<AcademicUnit, UUID> {
    List<AcademicUnit> findAllByInstitutionIdOrderByUnitNameAsc(UUID institutionId);
    List<AcademicUnit> findAllByInstitutionIdAndParentUnitIdOrderByUnitNameAsc(UUID institutionId, UUID parentUnitId);
    Optional<AcademicUnit> findByIdAndInstitutionId(UUID id, UUID institutionId);
    boolean existsByInstitutionIdAndUnitCodeIgnoreCase(UUID institutionId, String unitCode);
    long countByInstitutionIdAndStatus(UUID institutionId, AcademicUnit.Status status);
}
