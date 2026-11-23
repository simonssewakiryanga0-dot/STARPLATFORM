package com.starplatform.modules.academic.repository;

import com.starplatform.modules.academic.entity.UnitSubject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UnitSubjectRepository extends JpaRepository<UnitSubject, UUID> {
    List<UnitSubject> findAllByInstitutionIdAndAcademicUnitId(UUID institutionId, UUID academicUnitId);
    boolean existsByInstitutionIdAndAcademicUnitIdAndSubjectIdAndAcademicYearId(
            UUID institutionId, UUID academicUnitId, UUID subjectId, UUID academicYearId);
}
