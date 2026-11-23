package com.starplatform.modules.subscriptions.repository;

import com.starplatform.modules.subscriptions.entity.SubscriptionEntitlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubscriptionEntitlementRepository extends JpaRepository<SubscriptionEntitlement, UUID> {

    List<SubscriptionEntitlement> findAllByPlanIdOrderByFeatureCodeAsc(UUID planId);
}
