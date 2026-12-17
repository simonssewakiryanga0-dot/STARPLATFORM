package com.starplatform.modules.subscriptions.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SchoolBillingOverviewDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutResultDto;
import com.starplatform.modules.subscriptions.service.SubscriptionBillingService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Self-service STAR PLATFORM Subscription Billing endpoints for School Admins.
 * Scoped strictly to the authenticated school via JWT principal.
 */
@RestController
@RequestMapping("/api/v1/billing/subscription")
@PreAuthorize("hasRole('SCHOOL_ADMIN')")
@Tag(name = "School Subscription Billing", description = "School Admin self-service STAR PLATFORM subscription checkout, renewal, and receipts")
public class SchoolBillingController {

    private final SubscriptionBillingService billingService;

    public SchoolBillingController(SubscriptionBillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/me")
    @Operation(summary = "View active subscription plan, expiry date, available UGX plans, and payment history")
    public ResponseEntity<ApiResponse<SchoolBillingOverviewDto>> getMySubscriptionBilling(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Subscription billing overview retrieved",
                billingService.getSchoolBillingOverview(principal)
        ));
    }

    @PostMapping("/checkout")
    @Operation(summary = "Pay for or renew STAR PLATFORM subscription (idempotent UGX checkout)")
    public ResponseEntity<ApiResponse<SubscriptionCheckoutResultDto>> checkoutSubscription(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody SubscriptionCheckoutRequest request
    ) {
        SubscriptionCheckoutResultDto result = billingService.checkoutSubscription(principal, request);
        HttpStatus status = result.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        String msg = result.idempotentReplay()
                ? "Duplicate checkout prevented — existing subscription receipt returned"
                : "Subscription payment completed and plan activated";
        return ResponseEntity.status(status).body(ApiResponse.ok(msg, result));
    }

    @GetMapping(value = "/payments/{id}/receipt/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Download official STAR PLATFORM Subscription Receipt PDF")
    public ResponseEntity<byte[]> downloadSubscriptionReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        SubscriptionBillingService.GeneratedSubscriptionReceipt doc =
                billingService.generateReceiptPdf(principal, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.filename() + "\"")
                .body(doc.content());
    }
}
