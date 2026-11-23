package com.starplatform.modules.audit.repository;

import com.starplatform.modules.audit.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:institutionId IS NULL OR a.institutionId = :institutionId)
              AND (:action IS NULL OR LOWER(a.action) = LOWER(:action))
              AND (:level IS NULL OR a.level = :level)
              AND (:search IS NULL OR LOWER(a.action) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(a.entityType) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR (a.reason IS NOT NULL AND LOWER(a.reason) LIKE LOWER(CONCAT('%', :search, '%'))))
            ORDER BY a.createdAt DESC
            """)
    Page<AuditLog> search(
            @Param("institutionId") UUID institutionId,
            @Param("action") String action,
            @Param("level") AuditLog.AuditLevel level,
            @Param("search") String search,
            Pageable pageable
    );

    long countByCreatedAtAfter(Instant since);

    long countByLevel(AuditLog.AuditLevel level);
}
