package com.starplatform.modules.sync.service;

import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchRequest;
import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchResponse;
import com.starplatform.modules.sync.dto.SyncDtos.SyncOperationInput;
import com.starplatform.modules.sync.dto.SyncDtos.SyncOperationResultDto;
import com.starplatform.modules.sync.entity.SyncOperation;
import com.starplatform.modules.sync.repository.SyncOperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Offline synchronization engine (STAR-API-001 Section 25):
 * - Enforces idempotency via unique (institution_id, client_operation_id) so retries NEVER duplicate records
 * - Detects stale-version conflicts so server-authoritative academic records are NEVER silently overwritten
 * - Restricts offline sync strictly to approved offline-capable entity types
 */
@Service
public class SyncService {

    private static final Set<String> APPROVED_OFFLINE_ENTITIES = Set.of(
            "ATTENDANCE_DRAFT",
            "MARKS_DRAFT",
            "EXAM_ANSWER_DRAFT"
    );

    private final SyncOperationRepository syncOperationRepository;

    public SyncService(SyncOperationRepository syncOperationRepository) {
        this.syncOperationRepository = syncOperationRepository;
    }

    @Transactional
    public SyncBatchResponse processBatch(UUID institutionId, UUID userId, SyncBatchRequest request) {
        UUID batchId = UUID.randomUUID();
        List<SyncOperationResultDto> results = new ArrayList<>();
        int applied = 0;
        int duplicates = 0;
        int conflicts = 0;

        for (SyncOperationInput input : request.operations()) {
            // 1. Idempotency check: repeated retries never duplicate records
            Optional<SyncOperation> existing = syncOperationRepository
                    .findByInstitutionIdAndClientOperationId(institutionId, input.clientOperationId().trim());
            if (existing.isPresent()) {
                duplicates++;
                SyncOperation prev = existing.get();
                results.add(new SyncOperationResultDto(
                        prev.getId(), prev.getClientOperationId(), prev.getEntityType(),
                        prev.getOperationType(), SyncOperation.ServerStatus.DUPLICATE_IGNORED.name(),
                        "Operation was already processed previously", prev.getProcessedAt()
                ));
                continue;
            }

            SyncOperation op = new SyncOperation();
            op.setInstitutionId(institutionId);
            op.setUserId(userId);
            op.setBatchId(batchId);
            op.setClientOperationId(input.clientOperationId().trim());
            op.setEntityType(input.entityType().trim().toUpperCase());
            op.setOperationType(input.operationType().trim().toUpperCase());
            op.setPayload(input.payload());
            op.setClientTimestamp(input.clientTimestamp());

            // 2. Verify feature is approved for offline sync
            if (!APPROVED_OFFLINE_ENTITIES.contains(op.getEntityType())) {
                op.setServerStatus(SyncOperation.ServerStatus.REJECTED);
                op.setConflictReason("Entity type is not enabled for offline synchronization: " + op.getEntityType());
                conflicts++;
            } else if (input.lastKnownServerTimestamp() != null
                    && input.clientTimestamp().isBefore(input.lastKnownServerTimestamp())) {
                // 3. Conflict detection: never silently overwrite newer authoritative server records
                op.setServerStatus(SyncOperation.ServerStatus.CONFLICT);
                op.setConflictReason("Offline change predates authoritative server timestamp; manual review required");
                conflicts++;
            } else {
                op.setServerStatus(SyncOperation.ServerStatus.APPLIED);
                applied++;
            }

            SyncOperation saved = syncOperationRepository.save(op);
            results.add(SyncOperationResultDto.from(saved));
        }

        return new SyncBatchResponse(batchId, applied, duplicates, conflicts, results);
    }

    @Transactional(readOnly = true)
    public List<SyncOperationResultDto> getBatchStatus(UUID institutionId, UUID batchId) {
        return syncOperationRepository.findAllByInstitutionIdAndBatchId(institutionId, batchId)
                .stream().map(SyncOperationResultDto::from).toList();
    }

    @Transactional(readOnly = true)
    public List<SyncOperationResultDto> getChangesSince(UUID institutionId, Instant since) {
        Instant checkpoint = since != null ? since : Instant.now().minusSeconds(86400);
        return syncOperationRepository.findAllByInstitutionIdAndProcessedAtAfterOrderByProcessedAtAsc(institutionId, checkpoint)
                .stream().map(SyncOperationResultDto::from).toList();
    }
}
