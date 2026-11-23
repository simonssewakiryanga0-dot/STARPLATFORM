package com.starplatform.modules.sync.repository;

import com.starplatform.modules.sync.entity.SyncOperation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SyncOperationRepository extends JpaRepository<SyncOperation, UUID> {
    Optional<SyncOperation> findByInstitutionIdAndClientOperationId(UUID institutionId, String clientOperationId);
    List<SyncOperation> findAllByInstitutionIdAndBatchId(UUID institutionId, UUID batchId);
    List<SyncOperation> findAllByInstitutionIdAndProcessedAtAfterOrderByProcessedAtAsc(UUID institutionId, Instant since);
}
