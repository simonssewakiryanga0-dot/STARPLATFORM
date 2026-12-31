package com.starplatform.modules.feedback.repository;

import com.starplatform.modules.feedback.entity.UserFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UserFeedbackRepository extends JpaRepository<UserFeedback, UUID> {
    List<UserFeedback> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<UserFeedback> findAllByOrderByCreatedAtDesc();
    long countByStatus(UserFeedback.Status status);
}
