package com.starplatform.modules.auth.repository;

import com.starplatform.modules.auth.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

    @Query("SELECT s FROM UserSession s JOIN FETCH s.user WHERE s.sessionTokenHash = :tokenHash")
    Optional<UserSession> findBySessionTokenHashWithUser(@Param("tokenHash") String tokenHash);

    List<UserSession> findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(UUID userId);

    Optional<UserSession> findByIdAndUserId(UUID id, UUID userId);
}
