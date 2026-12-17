package com.starplatform.modules.subscriptions.repository;

import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionPaymentRepository extends JpaRepository<SubscriptionPayment, UUID> {

    Optional<SubscriptionPayment> findByIdempotencyKey(String idempotencyKey);

    Optional<SubscriptionPayment> findByIdAndInstitutionId(UUID id, UUID institutionId);

    List<SubscriptionPayment> findAllByInstitutionIdOrderByPaidAtDescCreatedAtDesc(UUID institutionId);

    List<SubscriptionPayment> findAllByOrderByPaidAtDescCreatedAtDesc();
}
