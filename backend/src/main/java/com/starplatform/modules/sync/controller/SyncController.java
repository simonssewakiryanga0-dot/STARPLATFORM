package com.starplatform.modules.sync.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchRequest;
import com.starplatform.modules.sync.dto.SyncDtos.SyncBatchResponse;
import com.starplatform.modules.sync.dto.SyncDtos.SyncOperationResultDto;
import com.starplatform.modules.sync.service.SyncService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sync")
@Tag(name = "Offline Synchronization", description = "Idempotent offline batch sync with conflict detection (STAR-API-001 Sec 25)")
public class SyncController {

    private final SyncService syncService;

    public SyncController(SyncService syncService) {
        this.syncService = syncService;
    }

    @PostMapping("/batches")
    @Operation(summary = "Submit pending offline operations (deduplicated & conflict-checked)")
    public ResponseEntity<ApiResponse<SyncBatchResponse>> submitBatch(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody SyncBatchRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Synchronization batch processed",
                syncService.processBatch(institutionId, principal.userId(), request)
        ));
    }

    @GetMapping("/status/{batchId}")
    @Operation(summary = "Check synchronization status for a submitted batch")
    public ResponseEntity<ApiResponse<List<SyncOperationResultDto>>> getBatchStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID batchId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Batch status retrieved",
                syncService.getBatchStatus(institutionId, batchId)
        ));
    }

    @GetMapping("/changes")
    @Operation(summary = "Retrieve server changes since a checkpoint timestamp")
    public ResponseEntity<ApiResponse<List<SyncOperationResultDto>>> getChanges(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) Instant since
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Changes retrieved",
                syncService.getChangesSince(institutionId, since)
        ));
    }
}
