package com.starplatform.modules.notifications.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.notifications.controller.NotificationController.CreateAnnouncementRequest;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * RLS-aware transactional service for school announcements and personal notifications.
 * Runs inside a @Transactional boundary so RlsTransactionAspect applies
 * app.current_institution_id / app.current_user_id before any repository call.
 */
@Service
public class NotificationService {

    private static final Set<String> ALLOWED_AUDIENCES = Set.of("USER", "ALL_SCHOOL", "STUDENTS", "TEACHERS");
    private static final Set<String> ALLOWED_PRIORITIES = Set.of("LOW", "NORMAL", "HIGH");

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public List<Notification> listByInstitution(UUID institutionId) {
        return notificationRepository.findAllByInstitutionIdOrderByCreatedAtDesc(institutionId);
    }

    @Transactional(readOnly = true)
    public List<Notification> listUnreadForUser(UUID userId) {
        return notificationRepository.findAllByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public Notification sendAnnouncement(UUID institutionId, UUID actorUserId, CreateAnnouncementRequest req) {
        String audience = req.targetAudience() != null && !req.targetAudience().isBlank()
                ? req.targetAudience().trim().toUpperCase()
                : "ALL_SCHOOL";
        if (!ALLOWED_AUDIENCES.contains(audience)) {
            throw new BusinessValidationException("INVALID_TARGET_AUDIENCE",
                    "Target audience must be one of: ALL_SCHOOL, STUDENTS, TEACHERS, USER");
        }

        String priority = req.priority() != null && !req.priority().isBlank()
                ? req.priority().trim().toUpperCase()
                : "NORMAL";
        if (!ALLOWED_PRIORITIES.contains(priority)) {
            throw new BusinessValidationException("INVALID_NOTIFICATION_PRIORITY",
                    "Priority must be one of: LOW, NORMAL, HIGH");
        }

        String notificationType = req.notificationType() != null && !req.notificationType().isBlank()
                ? req.notificationType().trim().toUpperCase()
                : "GENERAL";

        Notification n = new Notification();
        n.setInstitutionId(institutionId);
        n.setTitle(req.title().trim());
        n.setMessage(req.message().trim());
        n.setTargetAudience(audience);
        n.setNotificationType(notificationType);
        n.setPriority(priority);
        n.setCreatedBy(actorUserId);
        return notificationRepository.save(n);
    }

    @Transactional
    public Notification markAsRead(UUID userId, UUID notificationId) {
        Notification n = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notification not found"));
        n.setReadAt(Instant.now());
        return notificationRepository.save(n);
    }
}
