package com.starplatform.modules.payments.dto;

import com.starplatform.modules.payments.entity.GatewayPaymentIntent;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentGatewayDtos {

    private PaymentGatewayDtos() {
    }

    public record GatewayConfigDto(
            String activeProvider,
            boolean flutterwaveLiveConfigured,
            boolean sandboxMode,
            String currencyCode,
            List<String> supportedMethods
    ) {
    }

    public record InitiateGatewayPaymentRequest(
            @NotNull(message = "Payment scope is required (STUDENT_FEE or SUBSCRIPTION)")
            GatewayPaymentIntent.PaymentScope paymentScope,

            // Used when paymentScope = STUDENT_FEE
            UUID studentId,
            UUID invoiceId,
            @DecimalMin(value = "1.00", message = "Amount must be at least 1 UGX")
            BigDecimal amount,

            // Used when paymentScope = SUBSCRIPTION
            @Size(max = 50)
            String planCode,
            @Min(1) @Max(12)
            Integer billingPeriods,

            @NotBlank(message = "Payment method is required")
            @Size(max = 40)
            String paymentMethod,

            @Size(max = 30)
            String payerPhone,

            @NotBlank(message = "Idempotency key is required")
            @Size(max = 128)
            String idempotencyKey,

            @Size(max = 500)
            String notes
    ) {
    }

    public record GatewayPaymentIntentDto(
            UUID id,
            UUID institutionId,
            String paymentScope,
            String payerRole,
            UUID studentId,
            UUID invoiceId,
            UUID subscriptionPlanId,
            int billingPeriods,
            String provider,
            String paymentMethod,
            String txRef,
            BigDecimal amountUgx,
            String currencyCode,
            String payerPhone,
            String subaccountId,
            BigDecimal platformFeePercent,
            String status,
            String checkoutUrl,
            String providerTxId,
            String providerFlwRef,
            String failureReason,
            UUID settledStudentPaymentId,
            UUID settledSubscriptionPaymentId,
            String instructions,
            boolean idempotentReplay,
            Instant webhookVerifiedAt,
            Instant createdAt
    ) {
    }

    public record SchoolPayoutConfigRequest(
            @Size(max = 120) String flutterwaveSubaccountId,
            @Size(max = 120) String settlementBankName,
            @Size(max = 60) String settlementAccountMasked,
            @DecimalMin("0.00") @DecimalMax("25.00") BigDecimal platformFeePercent
    ) {
    }

    public record SchoolPayoutConfigDto(
            UUID institutionId,
            String institutionCode,
            String institutionName,
            String flutterwaveSubaccountId,
            String settlementBankName,
            String settlementAccountMasked,
            BigDecimal platformFeePercent,
            boolean splitSettlementReady
    ) {
    }

    public record WebhookAckDto(
            String status,
            String txRef,
            String message
    ) {
    }
}
