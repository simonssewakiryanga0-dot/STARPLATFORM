package com.starplatform.modules.superadmin.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.PlatformPaymentsSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentsResponseDto;
import com.starplatform.modules.superadmin.service.SuperAdminPaymentService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Phase 6: Multi-School Payment Routing endpoints strictly for SUPER_ADMIN.
 * - Aggregated cross-school totals are available read-only at /summary.
 * - Inspecting individual payments or downloading receipts strictly requires
 *   explicit school selection (institutionId) enforced server-side.
 */
@RestController
@RequestMapping("/api/v1/super-admin/payments")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Super Admin Multi-School Payments", description = "Platform-wide aggregated fee payments and explicitly school-scoped payment actions")
public class SuperAdminPaymentController {

    private final SuperAdminPaymentService paymentService;

    public SuperAdminPaymentController(SuperAdminPaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping("/summary")
    @Operation(summary = "View aggregated fee payment totals across all registered schools")
    public ResponseEntity<ApiResponse<PlatformPaymentsSummaryDto>> summary(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Platform payment summary retrieved",
                paymentService.getPlatformPaymentSummary(principal)
        ));
    }

    @GetMapping("/school")
    @Operation(summary = "List payments for an explicitly selected school (rejects missing institutionId)")
    public ResponseEntity<ApiResponse<ScopedSchoolPaymentsResponseDto>> listBySelectedSchoolQuery(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) UUID institutionId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "School payments retrieved",
                paymentService.listSchoolPayments(principal, institutionId)
        ));
    }

    @GetMapping("/schools/{institutionId}")
    @Operation(summary = "List payments strictly scoped to an explicitly selected school")
    public ResponseEntity<ApiResponse<ScopedSchoolPaymentsResponseDto>> listBySelectedSchoolPath(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "School payments retrieved",
                paymentService.listSchoolPayments(principal, institutionId)
        ));
    }

    @GetMapping(value = "/schools/{institutionId}/{paymentId}/receipt/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Download school-branded official receipt PDF for a payment inside the selected school")
    public ResponseEntity<byte[]> downloadReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId,
            @PathVariable UUID paymentId
    ) {
        SuperAdminPaymentService.GeneratedSchoolReceipt receipt =
                paymentService.downloadSchoolPaymentReceiptPdf(principal, institutionId, paymentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + receipt.filename() + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(receipt.content());
    }
}
