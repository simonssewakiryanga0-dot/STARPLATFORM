package com.starplatform.modules.institutions.repository;

import com.starplatform.modules.institutions.entity.Institution;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface InstitutionRepository extends JpaRepository<Institution, UUID> {

    Optional<Institution> findByInstitutionCodeIgnoreCase(String institutionCode);

    boolean existsByInstitutionCodeIgnoreCase(String institutionCode);

    long countByStatus(Institution.InstitutionStatus status);

    @Query("""
            SELECT i FROM Institution i
            WHERE (:type IS NULL OR i.institutionType = :type)
              AND (:status IS NULL OR i.status = :status)
              AND (CAST(:search AS string) IS NULL
                   OR LOWER(i.institutionName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                   OR LOWER(i.institutionCode) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                   OR (i.district IS NOT NULL AND LOWER(i.district) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))))
            ORDER BY i.createdAt DESC
            """)
    Page<Institution> search(
            @Param("type") Institution.InstitutionType type,
            @Param("status") Institution.InstitutionStatus status,
            @Param("search") String search,
            Pageable pageable
    );
}
