package com.starplatform.modules.academic.repository;

import com.starplatform.modules.academic.entity.AcademicPeriod;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AcademicPeriodRepository extends JpaRepository<AcademicPeriod, UUID> {
    List<AcademicPeriod> findAllByInstitutionIdOrderByStartDateAsc(UUID institutionId);
    List<AcademicPeriod> findAllByInstitutionIdAndAcademicYearIdOrderByStartDateAsc(UUID institutionId, UUID academicYearId);
    Optional<AcademicPeriod> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
