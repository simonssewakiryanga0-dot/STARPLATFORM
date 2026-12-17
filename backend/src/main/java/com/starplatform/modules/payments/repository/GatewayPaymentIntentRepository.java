package com.starplatform.modules.payments.repository;

import com.starplatform.modules.payments.entity.GatewayPaymentIntent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GatewayPaymentIntentRepository extends JpaRepository<GatewayPaymentIntent, UUID> {

    Optional<GatewayPaymentIntent> findByIdempotencyKey(String idempotencyKey);

    Optional<GatewayPaymentIntent> findByTxRef(String txRef);

    Optional<GatewayPaymentIntent> findByIdAndInstitutionId(UUID id, UUID institutionId);

    List<GatewayPaymentIntent> findAllByInstitutionIdAndPayerUserIdOrderByCreatedAtDesc(UUID institutionId, UUID payerUserId);
}
