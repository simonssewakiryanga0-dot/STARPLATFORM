package com.starplatform.modules.sync;

import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchRequest;
import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchResponse;
import com.starplatform.modules.sync.dto.SyncDtos.SyncOperationInput;
import com.starplatform.modules.sync.entity.SyncOperation;
import com.starplatform.modules.sync.repository.SyncOperationRepository;
import com.starplatform.modules.sync.service.SyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyncServiceTest {

    @Mock
    private SyncOperationRepository syncOperationRepository;

    private SyncService syncService;

    @BeforeEach
    void setUp() {
        syncService = new SyncService(syncOperationRepository);
    }

    @Test
    void deduplicatesRetriedOperationAndDetectsStaleConflict() {
        UUID instId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        SyncOperation alreadyApplied = new SyncOperation();
        alreadyApplied.setClientOperationId("op-retry-001");
        alreadyApplied.setEntityType("ATTENDANCE_DRAFT");
        alreadyApplied.setOperationType("UPSERT");
        alreadyApplied.setServerStatus(SyncOperation.ServerStatus.APPLIED);

        when(syncOperationRepository.findByInstitutionIdAndClientOperationId(instId, "op-retry-001"))
                .thenReturn(Optional.of(alreadyApplied));
        when(syncOperationRepository.findByInstitutionIdAndClientOperationId(instId, "op-conflict-002"))
                .thenReturn(Optional.empty());
        when(syncOperationRepository.findByInstitutionIdAndClientOperationId(instId, "op-valid-003"))
                .thenReturn(Optional.empty());
        when(syncOperationRepository.save(any(SyncOperation.class))).thenAnswer(inv -> inv.getArgument(0));

        Instant now = Instant.now();
        SyncBatchRequest req = new SyncBatchRequest(List.of(
                new SyncOperationInput("op-retry-001", "ATTENDANCE_DRAFT", "UPSERT", Map.of("present", 30), now, null),
                new SyncOperationInput("op-conflict-002", "MARKS_DRAFT", "UPDATE", Map.of("marks", 80), now.minusSeconds(300), now),
                new SyncOperationInput("op-valid-003", "EXAM_ANSWER_DRAFT", "SAVE", Map.of("q1", "A"), now, now.minusSeconds(60))
        ));

        SyncBatchResponse response = syncService.processBatch(instId, userId, req);

        assertThat(response.duplicateCount()).isEqualTo(1);
        assertThat(response.conflictCount()).isEqualTo(1);
        assertThat(response.appliedCount()).isEqualTo(1);
        assertThat(response.results().get(0).status()).isEqualTo("DUPLICATE_IGNORED");
        assertThat(response.results().get(1).status()).isEqualTo("CONFLICT");
        assertThat(response.results().get(2).status()).isEqualTo("APPLIED");
    }
}
