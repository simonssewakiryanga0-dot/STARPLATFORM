package com.starplatform.modules.subscriptions.service;

import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.CreatePlanRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.CreateSubscriptionRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EffectiveEntitlementsDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EntitlementDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.PlanDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.RenewSubscriptionRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionHistory;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionEntitlementRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages STAR PLATFORM subscription plans, renewals, and backend entitlement enforcement.
 * When a paid subscription expires, the institution gracefully transitions to FREE_TIER
 * entitlements while keeping 100% of historical school records preserved.
 */
@Service
public class SubscriptionService {

    public static final String FREE_PLAN_CODE = "FREE_TIER";

    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionEntitlementRepository entitlementRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionHistoryRepository historyRepository;
    private final InstitutionRepository institutionRepository;
    private final AuditService auditService;

    public SubscriptionService(
            SubscriptionPlanRepository planRepository,
            SubscriptionEntitlementRepository entitlementRepository,
            SubscriptionRepository subscriptionRepository,
            SubscriptionHistoryRepository historyRepository,
            InstitutionRepository institutionRepository,
            AuditService auditService
    ) {
        this.planRepository = planRepository;
        this.entitlementRepository = entitlementRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.historyRepository = historyRepository;
        this.institutionRepository = institutionRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<PlanDto> listPlans() {
        return planRepository.findAllByOrderByPriceAmountAsc().stream()
                .map(PlanDto::from)
                .toList();
    }

    @Transactional
    public PlanDto createPlan(CreatePlanRequest request, UUID actorUserId) {
        if (planRepository.existsByPlanCodeIgnoreCase(request.planCode().trim())) {
            throw new ConflictException("PLAN_CODE_EXISTS", "Subscription plan code already exists");
        }
        SubscriptionPlan plan = new SubscriptionPlan();
        plan.setPlanCode(request.planCode().trim().toUpperCase());
        plan.setPlanName(request.planName().trim());
        plan.setDescription(request.description());
        plan.setPriceAmount(request.priceAmount());
        plan.setCurrencyCode(request.currencyCode().toUpperCase());
        plan.setBillingInterval(request.billingInterval());
        plan.setActive(true);

        SubscriptionPlan saved = planRepository.save(plan);
        auditService.record(null, actorUserId, "SUBSCRIPTION_PLAN_CREATED", "SubscriptionPlan",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Created subscription plan " + saved.getPlanCode(),
                null, Map.of("planCode", saved.getPlanCode(), "priceAmount", saved.getPriceAmount()));
        return PlanDto.from(saved);
    }

    @Transactional
    public SubscriptionDto assignSubscription(CreateSubscriptionRequest request, UUID actorUserId) {
        Institution institution = institutionRepository.findById(request.institutionId())
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        SubscriptionPlan plan = planRepository.findByPlanCodeIgnoreCase(request.planCode().trim())
                .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Subscription plan not found"));

        Instant now = Instant.now();
        int days = request.durationDays() != null ? request.durationDays() : defaultDaysFor(plan);

        Subscription sub = new Subscription();
        sub.setInstitution(institution);
        sub.setPlan(plan);
        sub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
        sub.setStartsAt(now);
        sub.setEndsAt(plan.getBillingInterval() == SubscriptionPlan.BillingInterval.FREE
                ? null
                : now.plus(days, ChronoUnit.DAYS));
        sub.setAutoRenew(request.autoRenew());

        Subscription saved = subscriptionRepository.save(sub);

        SubscriptionHistory history = new SubscriptionHistory();
        history.setSubscriptionId(saved.getId());
        history.setInstitutionId(institution.getId());
        history.setNewPlanId(plan.getId());
        history.setChangeReason(StringUtils.hasText(request.reason()) ? request.reason() : "Initial subscription assigned");
        history.setChangedBy(actorUserId);
        historyRepository.save(history);

        auditService.record(institution.getId(), actorUserId, "SUBSCRIPTION_ASSIGNED", "Subscription",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, history.getChangeReason(),
                null, Map.of("planCode", plan.getPlanCode(), "endsAt", String.valueOf(saved.getEndsAt())));

        return SubscriptionDto.from(saved, now);
    }

    @Transactional
    public SubscriptionDto renewSubscription(UUID subscriptionId, RenewSubscriptionRequest request, UUID actorUserId) {
        Subscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_NOT_FOUND", "Subscription not found"));

        UUID previousPlanId = sub.getPlan().getId();
        SubscriptionPlan targetPlan = StringUtils.hasText(request.planCode())
                ? planRepository.findByPlanCodeIgnoreCase(request.planCode().trim())
                .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Subscription plan not found"))
                : sub.getPlan();

        Instant now = Instant.now();
        Instant baseDate = (sub.getEndsAt() != null && sub.getEndsAt().isAfter(now)) ? sub.getEndsAt() : now;

        sub.setPlan(targetPlan);
        sub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
        sub.setEndsAt(baseDate.plus(request.durationDays(), ChronoUnit.DAYS));
        Subscription saved = subscriptionRepository.save(sub);

        SubscriptionHistory history = new SubscriptionHistory();
        history.setSubscriptionId(saved.getId());
        history.setInstitutionId(saved.getInstitution().getId());
        history.setPreviousPlanId(previousPlanId);
        history.setNewPlanId(targetPlan.getId());
        history.setChangeReason(StringUtils.hasText(request.reason()) ? request.reason() : "Subscription renewed");
        history.setChangedBy(actorUserId);
        historyRepository.save(history);

        auditService.record(saved.getInstitution().getId(), actorUserId, "SUBSCRIPTION_RENEWED", "Subscription",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, history.getChangeReason(),
                Map.of("previousPlanId", previousPlanId.toString()),
                Map.of("newPlanCode", targetPlan.getPlanCode(), "endsAt", String.valueOf(saved.getEndsAt())));

        return SubscriptionDto.from(saved, now);
    }

    @Transactional(readOnly = true)
    public Optional<SubscriptionDto> getInstitutionSubscription(UUID institutionId) {
        Instant now = Instant.now();
        return subscriptionRepository.findLatestByInstitutionId(institutionId)
                .map(sub -> SubscriptionDto.from(sub, now));
    }

    /**
     * Resolves an institution's active feature entitlements on the backend.
     * Automatically falls back to FREE_TIER if the paid subscription has expired.
     */
    @Transactional(readOnly = true)
    public EffectiveEntitlementsDto getEffectiveEntitlements(UUID institutionId) {
        Instant now = Instant.now();
        Optional<Subscription> latest = subscriptionRepository.findLatestByInstitutionId(institutionId);

        SubscriptionPlan effectivePlan;
        boolean usingFreeFallback = false;

        if (latest.isPresent() && !latest.get().isExpiredAt(now)) {
            effectivePlan = latest.get().getPlan();
        } else {
            usingFreeFallback = true;
            effectivePlan = planRepository.findByPlanCodeIgnoreCase(FREE_PLAN_CODE)
                    .orElseThrow(() -> new IllegalStateException("FREE_TIER seed subscription plan missing"));
        }

        List<EntitlementDto> entitlements = entitlementRepository
                .findAllByPlanIdOrderByFeatureCodeAsc(effectivePlan.getId())
                .stream()
                .map(EntitlementDto::from)
                .toList();

        return new EffectiveEntitlementsDto(
                institutionId,
                effectivePlan.getPlanCode(),
                effectivePlan.getPlanName(),
                usingFreeFallback,
                entitlements
        );
    }

    private int defaultDaysFor(SubscriptionPlan plan) {
        return switch (plan.getBillingInterval()) {
            case MONTHLY -> 30;
            case TERMLY -> 120;
            case YEARLY -> 365;
            case FREE -> 0;
        };
    }
}
