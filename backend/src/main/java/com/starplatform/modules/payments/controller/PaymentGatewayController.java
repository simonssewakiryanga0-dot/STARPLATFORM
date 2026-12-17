package com.starplatform.modules.payments.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.GatewayConfigDto;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.GatewayPaymentIntentDto;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.InitiateGatewayPaymentRequest;
import com.starplatform.modules.payments.service.PaymentGatewayOrchestrationService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
 * Authenticated Payment Gateway endpoints (Option C — Flutterwave v3 Uganda & Sandbox).
 */
@RestController
@RequestMapping("/api/v1/payments/gateway")
@Tag(name = "Payment Gateway (Flutterwave / MoMo)", description = "Async UGX Mobile Money, Card, and Bank checkout with multi-school subaccounts")
public class PaymentGatewayController {

    private final PaymentGatewayOrchestrationService orchestrationService;

    public PaymentGatewayController(PaymentGatewayOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @GetMapping("/config")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Inspect active payment gateway mode (SANDBOX or FLUTTERWAVE)")
    public ResponseEntity<ApiResponse<GatewayConfigDto>> getConfig() {
        return ResponseEntity.ok(ApiResponse.ok("Payment gateway configuration retrieved", orchestrationService.getGatewayConfig()));
    }

    @PostMapping("/initiate")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'PARENT', 'STUDENT')")
    @Operation(summary = "Initiate an async UGX payment via Flutterwave / Mobile Money (or Sandbox)")
    public ResponseEntity<ApiResponse<GatewayPaymentIntentDto>> initiate(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody InitiateGatewayPaymentRequest request
    ) {
        GatewayPaymentIntentDto result = orchestrationService.initiatePayment(principal, request);
        HttpStatus status = result.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(ApiResponse.ok("Payment initiated", result));
    }

    @GetMapping("/intents/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Check current status of a payment intent")
    public ResponseEntity<ApiResponse<GatewayPaymentIntentDto>> getStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Payment intent retrieved",
                orchestrationService.getIntentStatus(principal, id)
        ));
    }

    @PostMapping("/intents/{id}/verify")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Trigger server-to-server Flutterwave verification and settle if successful")
    public ResponseEntity<ApiResponse<GatewayPaymentIntentDto>> verify(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Payment verification checked",
                orchestrationService.verifyIntentStatus(principal, id)
        ));
    }

    @PostMapping("/intents/{id}/sandbox-confirm")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'PARENT', 'STUDENT')")
    @Operation(summary = "Confirm a SANDBOX payment intent locally (disabled in live Flutterwave mode)")
    public ResponseEntity<ApiResponse<GatewayPaymentIntentDto>> confirmSandbox(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Sandbox payment confirmed and settled",
                orchestrationService.confirmSandboxIntent(principal, id)
        ));
    }
}
