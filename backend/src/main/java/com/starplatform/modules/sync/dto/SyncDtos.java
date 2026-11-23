package com.starplatform.modules.sync.dto;

import com.starplatform.modules.sync.entity.SyncOperation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SyncDtos {

    private SyncDtos() {
    }

    public record SyncOperationInput(
            @NotBlank @Size(max = 120) String clientOperationId,
            @NotBlank @Size(max = 80) String entityType,
            @NotBlank @Size(max = 40) String operationType,
            @NotNull Map<String, Object> payload,
            @NotNull Instant clientTimestamp,
            Instant lastKnownServerTimestamp
    ) {
    }

    public record SyncBatchRequest(
            @NotEmpty(message = "At least one queued operation is required")
            @Valid List<SyncOperationInput> operations
    ) {
    }

    public record SyncOperationResultDto(
            UUID id,
            String clientOperationId,
            String entityType,
            String operationType,
            String status,
            String conflictReason,
            Instant processedAt
    ) {
        public static SyncOperationResultDto from(SyncOperation op) {
            return new SyncOperationResultDto(
                    op.getId(), op.getClientOperationId(), op.getEntityType(),
                    op.getOperationType(), op.getServerStatus().name(),
                    op.getConflictReason(), op.getProcessedAt()
            );
        }
    }

    public record SyncBatchResponse(
            UUID batchId,
            int appliedCount,
            int duplicateCount,
            int conflictCount,
            List<SyncOperationResultDto> results
    ) {
    }
}
