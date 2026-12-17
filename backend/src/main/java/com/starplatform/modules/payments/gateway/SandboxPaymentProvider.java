package com.starplatform.modules.payments.gateway;

import com.starplatform.modules.payments.config.PaymentGatewayProperties;
import com.starplatform.modules.payments.entity.GatewayPaymentIntent;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Local/Staging Sandbox Payment Gateway provider.
 * Simulates the real asynchronous PENDING -> Webhook/Verify -> COMPLETED flow
 * with zero external API keys so engineers and schools can safely verify end-to-end
 * checkout, subaccount routing, webhook signatures, and receipt PDFs before live keys.
 */
@Component
public class SandboxPaymentProvider implements PaymentGatewayProvider {

    public static final String DEFAULT_SANDBOX_WEBHOOK_HASH = "star-sandbox-flw-hash";

    private final PaymentGatewayProperties properties;

    public SandboxPaymentProvider(PaymentGatewayProperties properties) {
        this.properties = properties;
    }

    @Override
    public GatewayPaymentIntent.GatewayProvider providerType() {
        return GatewayPaymentIntent.GatewayProvider.SANDBOX;
    }

    @Override
    public InitiationResult initiate(InitiationCommand command) {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String providerTxId = "SBX-" + suffix;
        String flwRef = "FLW-SBX-" + suffix;
        String instructions = "Sandbox mode active: approve the simulated Mobile Money / Flutterwave prompt "
                + "using 'Confirm Sandbox Payment' or send a signed webhook to /api/v1/webhooks/payments/flutterwave.";
        return new InitiationResult(true, null, providerTxId, flwRef, instructions, null);
    }

    @Override
    public VerificationResult verifyTransaction(String txRef, String providerTxId) {
        // In sandbox mode, manual verification without explicit sandbox confirmation remains PENDING
        // unless confirmed via webhook or the sandbox confirmation action.
        return new VerificationResult(
                VerifiedStatus.PENDING,
                txRef,
                providerTxId,
                providerTxId != null ? "FLW-" + providerTxId : null,
                null,
                "UGX",
                "Awaiting payer PIN approval (Sandbox)"
        );
    }

    @Override
    public boolean verifyWebhookSignature(String signatureHeader) {
        if (!StringUtils.hasText(signatureHeader)) {
            return false;
        }
        String configured = properties.getFlutterwave().getWebhookSecretHash();
        String expected = StringUtils.hasText(configured) ? configured.trim() : DEFAULT_SANDBOX_WEBHOOK_HASH;
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8)
        );
    }
}
