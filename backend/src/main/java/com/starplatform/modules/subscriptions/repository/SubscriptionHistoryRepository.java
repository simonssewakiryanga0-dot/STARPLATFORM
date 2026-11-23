package com.starplatform.modules.subscriptions.repository;

import com.starplatform.modules.subscriptions.entity.SubscriptionHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubscriptionHistoryRepository extends JpaRepository<SubscriptionHistory, UUID> {

    List<SubscriptionHistory> findAllBySubscriptionIdOrderByChangedAtDesc(UUID subscriptionId);
}
