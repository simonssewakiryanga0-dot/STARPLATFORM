package com.starplatform.modules.subscriptions.dto;

import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EffectiveEntitlementsDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.PlanDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SubscriptionBillingDtos {

    private SubscriptionBillingDtos() {
    }

    public record SubscriptionCheckoutRequest(
            @NotBlank(message = "Subscription plan code is required")
            @Size(max = 50)
            String planCode,

            @Min(value = 1, message = "Billing periods must be at least 1")
            @Max(value = 12, message = "Billing periods cannot exceed 12")
            Integer billingPeriods,

            @NotNull(message = "Payment method is required")
            SubscriptionPayment.PaymentMethod paymentMethod,

            @Size(max = 30)
            String payerPhone,

            @Size(max = 120)
            String providerReference,

            @NotBlank(message = "Idempotency key is required")
            @Size(max = 128)
            String idempotencyKey,

            @Size(max = 500)
            String notes
    ) {
    }

    public record SubscriptionPaymentDto(
            UUID id,
            UUID institutionId,
            String institutionCode,
            String institutionName,
            UUID subscriptionId,
            UUID subscriptionPlanId,
            String planCode,
            String planName,
            String billingInterval,
            BigDecimal amountUgx,
            String currencyCode,
            String paymentMethod,
            String payerPhone,
            String paymentStatus,
            String providerReference,
            String receiptNumber,
            String notes,
            Instant paidAt,
            Instant createdAt
    ) {
    }

    public record SchoolBillingOverviewDto(
            UUID institutionId,
            String institutionCode,
            String institutionName,
            SubscriptionDto currentSubscription,
            EffectiveEntitlementsDto entitlements,
            List<PlanDto> availablePlans,
            BigDecimal totalPaidUgx,
            String currencyCode,
            List<SubscriptionPaymentDto> payments
    ) {
    }

    public record SubscriptionCheckoutResultDto(
            SubscriptionPaymentDto payment,
            SubscriptionDto subscription,
            boolean idempotentReplay
    ) {
    }

    public record SuperAdminSubscriptionRevenueDto(
            BigDecimal totalRevenueUgx,
            long totalPaymentsCount,
            long payingSchoolsCount,
            String currencyCode,
            List<SubscriptionPaymentDto> payments
    ) {
    }
}
