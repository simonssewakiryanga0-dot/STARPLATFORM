package com.starplatform.modules.audit.service;

import com.starplatform.common.response.PageResponse;
import com.starplatform.modules.audit.dto.AuditLogDto;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.repository.AuditLogRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(
            UUID institutionId,
            UUID userId,
            String action,
            String entityType,
            UUID entityId,
            AuditLog.AuditLevel level,
            String reason,
            Map<String, Object> oldValues,
            Map<String, Object> newValues
    ) {
        AuditLog entry = new AuditLog();
        entry.setInstitutionId(institutionId);
        entry.setUserId(userId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setLevel(level != null ? level : AuditLog.AuditLevel.INFO);
        entry.setReason(reason);
        entry.setOldValues(oldValues);
        entry.setNewValues(newValues);
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogDto> searchLogs(
            UUID institutionId,
            String action,
            AuditLog.AuditLevel level,
            String search,
            Pageable pageable
    ) {
        Page<AuditLogDto> page = auditLogRepository
                .search(institutionId, normalize(action), level, normalize(search), pageable)
                .map(AuditLogDto::from);
        return PageResponse.from(page);
    }

    private String normalize(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
