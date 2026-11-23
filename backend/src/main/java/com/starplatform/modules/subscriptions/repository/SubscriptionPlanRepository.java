package com.starplatform.modules.subscriptions.repository;

import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {

    Optional<SubscriptionPlan> findByPlanCodeIgnoreCase(String planCode);

    boolean existsByPlanCodeIgnoreCase(String planCode);

    List<SubscriptionPlan> findAllByOrderByPriceAmountAsc();
}
