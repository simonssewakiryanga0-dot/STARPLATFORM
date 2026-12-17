package com.starplatform.modules.payments.gateway;

import com.starplatform.modules.payments.entity.GatewayPaymentIntent;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Pluggable payment gateway provider SPI (Option C).
 * Implementations: FlutterwavePaymentProvider (live Uganda UGX MoMo/Card/Subaccounts)
 * and SandboxPaymentProvider (safe local testing with full PENDING -> COMPLETED lifecycle).
 */
public interface PaymentGatewayProvider {

    GatewayPaymentIntent.GatewayProvider providerType();

    record InitiationCommand(
            String txRef,
            BigDecimal amountUgx,
            String currencyCode,
            String paymentMethod,
            String customerName,
            String customerEmail,
            String customerPhone,
            String title,
            String description,
            String subaccountId,
            BigDecimal platformFeePercent,
            Map<String, Object> metadata
    ) {
    }

    record InitiationResult(
            boolean accepted,
            String checkoutUrl,
            String providerTxId,
            String providerFlwRef,
            String instructions,
            String errorMessage
    ) {
    }

    enum VerifiedStatus {
        SUCCESSFUL, PENDING, FAILED
    }

    record VerificationResult(
            VerifiedStatus status,
            String txRef,
            String providerTxId,
            String providerFlwRef,
            BigDecimal verifiedAmount,
            String verifiedCurrency,
            String failureReason
    ) {
    }

    InitiationResult initiate(InitiationCommand command);

    VerificationResult verifyTransaction(String txRef, String providerTxId);

    boolean verifyWebhookSignature(String signatureHeader);
}
