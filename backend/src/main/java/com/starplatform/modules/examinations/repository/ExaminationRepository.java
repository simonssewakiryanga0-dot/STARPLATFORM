package com.starplatform.modules.examinations.repository;

import com.starplatform.modules.examinations.entity.Examination;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExaminationRepository extends JpaRepository<Examination, UUID> {

    List<Examination> findAllByInstitutionIdOrderByStartAtDescCreatedAtDesc(UUID institutionId);

    Optional<Examination> findByIdAndInstitutionId(UUID id, UUID institutionId);

    @Query("""
            SELECT COUNT(e) > 0 FROM Examination e
            WHERE e.institutionId = :institutionId
              AND e.academicUnitId = :academicUnitId
              AND e.status IN ('SCHEDULED', 'ACTIVE')
              AND e.startAt IS NOT NULL AND e.endAt IS NOT NULL
              AND e.startAt < :endAt AND e.endAt > :startAt
            """)
    boolean hasOverlappingExam(
            @Param("institutionId") UUID institutionId,
            @Param("academicUnitId") UUID academicUnitId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt
    );
}
