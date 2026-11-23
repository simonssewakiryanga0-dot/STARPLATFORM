package com.starplatform.modules.subscriptions.dto;

import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionEntitlement;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SubscriptionDtos {

    private SubscriptionDtos() {
    }

    public record PlanDto(
            UUID id,
            String planCode,
            String planName,
            String description,
            BigDecimal priceAmount,
            String currencyCode,
            String billingInterval,
            boolean active
    ) {
        public static PlanDto from(SubscriptionPlan plan) {
            return new PlanDto(
                    plan.getId(),
                    plan.getPlanCode(),
                    plan.getPlanName(),
                    plan.getDescription(),
                    plan.getPriceAmount(),
                    plan.getCurrencyCode(),
                    plan.getBillingInterval().name(),
                    plan.isActive()
            );
        }
    }

    public record CreatePlanRequest(
            @NotBlank @Size(max = 50) String planCode,
            @NotBlank @Size(max = 100) String planName,
            String description,
            @NotNull @DecimalMin("0.00") BigDecimal priceAmount,
            @NotBlank @Size(min = 3, max = 3) String currencyCode,
            @NotNull SubscriptionPlan.BillingInterval billingInterval
    ) {
    }

    public record CreateSubscriptionRequest(
            @NotNull UUID institutionId,
            @NotBlank String planCode,
            @Min(1) Integer durationDays,
            boolean autoRenew,
            String reason
    ) {
    }

    public record RenewSubscriptionRequest(
            String planCode,
            @NotNull @Min(1) Integer durationDays,
            String reason
    ) {
    }

    public record SubscriptionDto(
            UUID id,
            UUID institutionId,
            String planCode,
            String planName,
            BigDecimal priceAmount,
            String currencyCode,
            String status,
            Instant startsAt,
            Instant endsAt,
            boolean autoRenew,
            boolean expiredFallbackToFree
    ) {
        public static SubscriptionDto from(Subscription sub, Instant now) {
            boolean expired = sub.isExpiredAt(now);
            return new SubscriptionDto(
                    sub.getId(),
                    sub.getInstitution().getId(),
                    sub.getPlan().getPlanCode(),
                    sub.getPlan().getPlanName(),
                    sub.getPlan().getPriceAmount(),
                    sub.getPlan().getCurrencyCode(),
                    expired ? Subscription.SubscriptionStatus.EXPIRED.name() : sub.getStatus().name(),
                    sub.getStartsAt(),
                    sub.getEndsAt(),
                    sub.isAutoRenew(),
                    expired
            );
        }
    }

    public record EntitlementDto(
            String featureCode,
            Long limitValue,
            boolean enabled
    ) {
        public static EntitlementDto from(SubscriptionEntitlement e) {
            return new EntitlementDto(e.getFeatureCode(), e.getLimitValue(), e.isEnabled());
        }
    }

    public record EffectiveEntitlementsDto(
            UUID institutionId,
            String effectivePlanCode,
            String effectivePlanName,
            boolean usingFreeFallback,
            List<EntitlementDto> entitlements
    ) {
    }
}
