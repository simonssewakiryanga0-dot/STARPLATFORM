package com.starplatform.modules.audit.dto;

import com.starplatform.modules.audit.entity.AuditLog;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLogDto(
        UUID id,
        UUID institutionId,
        UUID userId,
        String action,
        String entityType,
        UUID entityId,
        String level,
        Map<String, Object> oldValues,
        Map<String, Object> newValues,
        String reason,
        String ipAddress,
        Instant createdAt
) {

    public static AuditLogDto from(AuditLog log) {
        return new AuditLogDto(
                log.getId(),
                log.getInstitutionId(),
                log.getUserId(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getLevel().name(),
                log.getOldValues(),
                log.getNewValues(),
                log.getReason(),
                log.getIpAddress(),
                log.getCreatedAt()
        );
    }
}
