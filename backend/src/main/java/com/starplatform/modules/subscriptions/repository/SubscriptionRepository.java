package com.starplatform.modules.subscriptions.repository;

import com.starplatform.modules.subscriptions.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

    @Query("""
            SELECT s FROM Subscription s
            JOIN FETCH s.plan
            JOIN FETCH s.institution
            WHERE s.institution.id = :institutionId
            ORDER BY s.createdAt DESC
            LIMIT 1
            """)
    Optional<Subscription> findLatestByInstitutionId(@Param("institutionId") UUID institutionId);

    long countByStatus(Subscription.SubscriptionStatus status);
}
