package com.starplatform.modules.payments.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.WebhookAckDto;
import com.starplatform.modules.payments.service.PaymentGatewayOrchestrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public Webhook Receiver for Flutterwave v3 asynchronous payment callbacks.
 * Authenticated strictly via constant-time `verif-hash` signature verification
 * followed by mandatory server-to-server Flutterwave transaction re-verification.
 */
@RestController
@RequestMapping("/api/v1/webhooks/payments")
@Tag(name = "Payment Webhooks", description = "Signed asynchronous payment gateway webhook receivers")
public class PaymentWebhookController {

    private final PaymentGatewayOrchestrationService orchestrationService;

    public PaymentWebhookController(PaymentGatewayOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @PostMapping("/flutterwave")
    @Operation(summary = "Receive and verify Flutterwave v3 webhook event (requires valid verif-hash header)")
    public ResponseEntity<ApiResponse<WebhookAckDto>> receiveFlutterwaveWebhook(
            @RequestHeader(value = "verif-hash", required = false) String verifHash,
            @RequestBody String rawBody
    ) {
        WebhookAckDto ack = orchestrationService.handleFlutterwaveWebhook(verifHash, rawBody);
        return ResponseEntity.ok(ApiResponse.ok("Webhook acknowledged", ack));
    }
}
