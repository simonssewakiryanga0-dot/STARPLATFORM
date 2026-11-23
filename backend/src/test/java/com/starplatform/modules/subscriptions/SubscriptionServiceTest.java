package com.starplatform.modules.subscriptions;

import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EffectiveEntitlementsDto;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionEntitlement;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionEntitlementRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.modules.subscriptions.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {

    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SubscriptionEntitlementRepository entitlementRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionHistoryRepository historyRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private AuditService auditService;

    private SubscriptionService subscriptionService;

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionService(
                planRepository,
                entitlementRepository,
                subscriptionRepository,
                historyRepository,
                institutionRepository,
                auditService
        );
    }

    @Test
    void expiredPaidSubscriptionFallsBackToFreeTierEntitlements() {
        UUID institutionId = UUID.randomUUID();
        UUID premiumPlanId = UUID.randomUUID();
        UUID freePlanId = UUID.randomUUID();

        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", institutionId);

        SubscriptionPlan premiumPlan = new SubscriptionPlan();
        ReflectionTestUtils.setField(premiumPlan, "id", premiumPlanId);
        premiumPlan.setPlanCode("PREMIUM_UG");
        premiumPlan.setPlanName("Premium Institution");

        SubscriptionPlan freePlan = new SubscriptionPlan();
        ReflectionTestUtils.setField(freePlan, "id", freePlanId);
        freePlan.setPlanCode("FREE_TIER");
        freePlan.setPlanName("Free Access Plan");

        Subscription expiredSub = new Subscription();
        expiredSub.setInstitution(school);
        expiredSub.setPlan(premiumPlan);
        expiredSub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
        expiredSub.setStartsAt(Instant.now().minus(400, ChronoUnit.DAYS));
        expiredSub.setEndsAt(Instant.now().minus(1, ChronoUnit.DAYS)); // expired yesterday

        SubscriptionEntitlement freeLimit = new SubscriptionEntitlement();
        freeLimit.setPlan(freePlan);
        freeLimit.setFeatureCode("MAX_STUDENTS");
        freeLimit.setLimitValue(100L);
        freeLimit.setEnabled(true);

        when(subscriptionRepository.findLatestByInstitutionId(institutionId)).thenReturn(Optional.of(expiredSub));
        when(planRepository.findByPlanCodeIgnoreCase("FREE_TIER")).thenReturn(Optional.of(freePlan));
        when(entitlementRepository.findAllByPlanIdOrderByFeatureCodeAsc(freePlanId)).thenReturn(List.of(freeLimit));

        EffectiveEntitlementsDto result = subscriptionService.getEffectiveEntitlements(institutionId);

        assertThat(result.usingFreeFallback()).isTrue();
        assertThat(result.effectivePlanCode()).isEqualTo("FREE_TIER");
        assertThat(result.entitlements()).hasSize(1);
        assertThat(result.entitlements().get(0).limitValue()).isEqualTo(100L);
    }
}
