package com.starplatform.modules.superadmin.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.SchoolPayoutConfigDto;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.SchoolPayoutConfigRequest;
import com.starplatform.modules.payments.service.PaymentGatewayOrchestrationService;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SuperAdminSubscriptionRevenueDto;
import com.starplatform.modules.subscriptions.service.SubscriptionBillingService;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.PlatformPaymentsSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentsResponseDto;
import com.starplatform.modules.superadmin.service.SuperAdminPaymentService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Phase 6 + Stage 1 Revenue Split + Option C Subaccounts: Multi-School Payment Routing strictly for SUPER_ADMIN.
 * - Tab 1 (My Subscription Revenue): /subscriptions & /subscriptions/{paymentId}/receipt/pdf
 * - Tab 2 (School Fee Collections Oversight & Payout Subaccounts): /summary, /school, /schools/{institutionId}*
 */
@RestController
@RequestMapping("/api/v1/super-admin/payments")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Super Admin Multi-School Payments", description = "Platform subscription revenue (Schools -> STAR PLATFORM) and school-scoped fee collections oversight")
public class SuperAdminPaymentController {

    private final SuperAdminPaymentService paymentService;
    private final ObjectProvider<SubscriptionBillingService> subscriptionBillingServiceProvider;
    private final ObjectProvider<PaymentGatewayOrchestrationService> gatewayServiceProvider;

    @Autowired
    public SuperAdminPaymentController(
            SuperAdminPaymentService paymentService,
            ObjectProvider<SubscriptionBillingService> subscriptionBillingServiceProvider,
            ObjectProvider<PaymentGatewayOrchestrationService> gatewayServiceProvider
    ) {
        this.paymentService = paymentService;
        this.subscriptionBillingServiceProvider = subscriptionBillingServiceProvider;
        this.gatewayServiceProvider = gatewayServiceProvider;
    }

    @GetMapping("/subscriptions")
    @Operation(summary = "View STAR PLATFORM subscription revenue paid by schools (Schools -> STAR PLATFORM)")
    public ResponseEntity<ApiResponse<SuperAdminSubscriptionRevenueDto>> subscriptionRevenue(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        SubscriptionBillingService billingService = subscriptionBillingServiceProvider.getIfAvailable();
        if (billingService == null) {
            throw new IllegalStateException("SubscriptionBillingService is not configured");
        }
        return ResponseEntity.ok(ApiResponse.ok(
                "Platform subscription revenue retrieved",
                billingService.getSuperAdminSubscriptionRevenue(principal)
        ));
    }

    @GetMapping(value = "/subscriptions/{paymentId}/receipt/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Download official STAR PLATFORM Subscription Receipt PDF for any school payment")
    public ResponseEntity<byte[]> downloadSubscriptionReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID paymentId
    ) {
        SubscriptionBillingService billingService = subscriptionBillingServiceProvider.getIfAvailable();
        if (billingService == null) {
            throw new IllegalStateException("SubscriptionBillingService is not configured");
        }
        SubscriptionBillingService.GeneratedSubscriptionReceipt doc =
                billingService.generateReceiptPdf(principal, paymentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.filename() + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(doc.content());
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

    @GetMapping("/schools/{institutionId}/payout-config")
    @Operation(summary = "View Flutterwave multi-school payout subaccount configuration for a selected school")
    public ResponseEntity<ApiResponse<SchoolPayoutConfigDto>> getSchoolPayoutConfig(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId
    ) {
        PaymentGatewayOrchestrationService gw = gatewayServiceProvider.getIfAvailable();
        if (gw == null) {
            throw new IllegalStateException("PaymentGatewayOrchestrationService is not configured");
        }
        return ResponseEntity.ok(ApiResponse.ok(
                "School payout configuration retrieved",
                gw.getSchoolPayoutConfig(principal, institutionId)
        ));
    }

    @PatchMapping("/schools/{institutionId}/payout-config")
    @Operation(summary = "Configure Flutterwave split-settlement subaccount and platform fee % for a selected school")
    public ResponseEntity<ApiResponse<SchoolPayoutConfigDto>> updateSchoolPayoutConfig(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId,
            @Valid @RequestBody SchoolPayoutConfigRequest request
    ) {
        PaymentGatewayOrchestrationService gw = gatewayServiceProvider.getIfAvailable();
        if (gw == null) {
            throw new IllegalStateException("PaymentGatewayOrchestrationService is not configured");
        }
        return ResponseEntity.ok(ApiResponse.ok(
                "School payout subaccount updated",
                gw.updateSchoolPayoutConfig(principal, institutionId, request)
        ));
    }
}
