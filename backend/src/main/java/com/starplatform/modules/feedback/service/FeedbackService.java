package com.starplatform.modules.feedback.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackSummaryDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.RespondFeedbackRequest;
import com.starplatform.modules.feedback.dto.FeedbackDtos.SubmitFeedbackRequest;
import com.starplatform.modules.feedback.entity.UserFeedback;
import com.starplatform.modules.feedback.repository.UserFeedbackRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.repository.NotificationRepository;
import com.starplatform.security.StarPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * RLS-aware transactional service for direct User-to-Super-Admin feedback.
 *
 * Security guarantees:
 * - Every authenticated user can submit feedback and read ONLY their own entries.
 * - Only verified SUPER_ADMIN sessions can list all feedback, view platform summary,
 *   or respond (and responses notify the original submitter via an in-app Notification).
 * - Sender identity (name, email, role) and institution name are snapshotted at
 *   submission time from the authenticated principal so Super Admin always knows
 *   who sent the feedback and from which school.
 */
@Service
public class FeedbackService {

    private final UserFeedbackRepository feedbackRepository;
    private final InstitutionRepository institutionRepository;
    private final NotificationRepository notificationRepository;

    public FeedbackService(
            UserFeedbackRepository feedbackRepository,
            InstitutionRepository institutionRepository,
            NotificationRepository notificationRepository
    ) {
        this.feedbackRepository = feedbackRepository;
        this.institutionRepository = institutionRepository;
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public FeedbackDto submitFeedback(StarPrincipal principal, SubmitFeedbackRequest req) {
        String subject = req.subject() != null ? req.subject().trim() : "";
        String message = req.message() != null ? req.message().trim() : "";
        if (subject.isEmpty()) {
            throw new BusinessValidationException("VALIDATION_ERROR", "Feedback subject is required");
        }
        if (message.isEmpty()) {
            throw new BusinessValidationException("VALIDATION_ERROR", "Feedback message is required");
        }
        if (req.rating() != null && (req.rating() < 1 || req.rating() > 5)) {
            throw new BusinessValidationException("VALIDATION_ERROR", "Rating must be between 1 and 5");
        }

        UserFeedback feedback = new UserFeedback();
        feedback.setReferenceNumber(generateReferenceNumber());
        feedback.setUserId(principal.userId());
        feedback.setInstitutionId(principal.institutionId());
        feedback.setSenderName(resolveSenderName(principal));
        feedback.setSenderEmail(principal.email());
        feedback.setSenderRole(resolvePrimaryRole(principal));
        feedback.setInstitutionName(resolveInstitutionName(principal.institutionId()));
        feedback.setCategory(req.category() != null ? req.category() : UserFeedback.Category.SUGGESTION);
        feedback.setRating(req.rating() != null ? req.rating().shortValue() : null);
        feedback.setSubject(subject);
        feedback.setMessage(message);
        feedback.setSourceClient(req.sourceClient() != null ? req.sourceClient() : UserFeedback.SourceClient.WEB);
        String pageContext = req.pageUrlOrScreen() != null ? req.pageUrlOrScreen().trim() : null;
        feedback.setPageUrlOrScreen(pageContext != null && !pageContext.isEmpty() ? pageContext : null);
        feedback.setStatus(UserFeedback.Status.NEW);

        return FeedbackDto.fromEntity(feedbackRepository.save(feedback));
    }

    @Transactional(readOnly = true)
    public List<FeedbackDto> listMyFeedback(StarPrincipal principal) {
        return feedbackRepository.findAllByUserIdOrderByCreatedAtDesc(principal.userId())
                .stream()
                .map(FeedbackDto::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FeedbackDto> listAllFeedback(
            UserFeedback.Status status,
            UserFeedback.Category category,
            Integer rating,
            String role,
            String search
    ) {
        String normalizedRole = (role != null && !role.isBlank())
                ? role.trim().toUpperCase(Locale.ROOT)
                : null;
        String normalizedSearch = (search != null && !search.isBlank())
                ? search.trim().toLowerCase(Locale.ROOT)
                : null;

        return feedbackRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(f -> status == null || f.getStatus() == status)
                .filter(f -> category == null || f.getCategory() == category)
                .filter(f -> rating == null || (f.getRating() != null && f.getRating().intValue() == rating))
                .filter(f -> normalizedRole == null || normalizedRole.equalsIgnoreCase(f.getSenderRole()))
                .filter(f -> normalizedSearch == null || matchesSearch(f, normalizedSearch))
                .map(FeedbackDto::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public FeedbackSummaryDto getSummary() {
        List<UserFeedback> all = feedbackRepository.findAllByOrderByCreatedAtDesc();
        long newCount = 0;
        long reviewedCount = 0;
        long plannedCount = 0;
        long resolvedCount = 0;
        long dismissedCount = 0;
        long ratedCount = 0;
        long ratingSum = 0;

        Map<Integer, Long> ratingBreakdown = new LinkedHashMap<>();
        for (int star = 1; star <= 5; star++) {
            ratingBreakdown.put(star, 0L);
        }

        for (UserFeedback f : all) {
            switch (f.getStatus()) {
                case NEW -> newCount++;
                case REVIEWED -> reviewedCount++;
                case PLANNED -> plannedCount++;
                case RESOLVED -> resolvedCount++;
                case DISMISSED -> dismissedCount++;
            }
            if (f.getRating() != null) {
                int r = f.getRating().intValue();
                if (r >= 1 && r <= 5) {
                    ratedCount++;
                    ratingSum += r;
                    ratingBreakdown.put(r, ratingBreakdown.get(r) + 1L);
                }
            }
        }

        double averageRating = ratedCount == 0
                ? 0.0
                : Math.round(((double) ratingSum / ratedCount) * 10.0) / 10.0;

        return new FeedbackSummaryDto(
                all.size(),
                newCount,
                reviewedCount,
                plannedCount,
                resolvedCount,
                dismissedCount,
                averageRating,
                ratedCount,
                ratingBreakdown
        );
    }

    @Transactional
    public FeedbackDto respond(StarPrincipal superAdmin, UUID feedbackId, RespondFeedbackRequest req) {
        UserFeedback feedback = feedbackRepository.findById(feedbackId)
                .orElseThrow(() -> new ResourceNotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found"));

        feedback.setStatus(req.status());
        String replyText = req.superAdminReply() != null ? req.superAdminReply().trim() : null;
        if (replyText != null) {
            feedback.setSuperAdminReply(replyText.isEmpty() ? null : replyText);
        }
        feedback.setRespondedBy(superAdmin.userId());
        Instant now = Instant.now();
        feedback.setRespondedAt(now);
        feedback.setUpdatedAt(now);

        UserFeedback saved = feedbackRepository.save(feedback);

        // Notify the original submitter about the Super Admin response / status update.
        // Because the caller is a verified SUPER_ADMIN, PostgreSQL Forced RLS on notifications
        // allows writing directly to the submitter's user_id.
        if ((replyText != null && !replyText.isEmpty())
                || req.status() == UserFeedback.Status.PLANNED
                || req.status() == UserFeedback.Status.RESOLVED
                || req.status() == UserFeedback.Status.REVIEWED) {
            Notification notice = new Notification();
            notice.setInstitutionId(saved.getInstitutionId());
            notice.setUserId(saved.getUserId());
            notice.setTargetAudience("USER");
            notice.setNotificationType("FEEDBACK_REPLY");
            notice.setPriority("NORMAL");
            notice.setTitle("Super Admin Reply (" + saved.getReferenceNumber() + ")");
            String statusLabel = saved.getStatus().name().replace('_', ' ');
            notice.setMessage(replyText != null && !replyText.isEmpty()
                    ? "Status: " + statusLabel + " — " + replyText
                    : "Your feedback \"" + saved.getSubject() + "\" is now marked as " + statusLabel + ".");
            notice.setCreatedBy(superAdmin.userId());
            notificationRepository.save(notice);
        }

        return FeedbackDto.fromEntity(saved);
    }

    private boolean matchesSearch(UserFeedback f, String q) {
        return containsIgnoreCase(f.getReferenceNumber(), q)
                || containsIgnoreCase(f.getSenderName(), q)
                || containsIgnoreCase(f.getSenderEmail(), q)
                || containsIgnoreCase(f.getSenderRole(), q)
                || containsIgnoreCase(f.getInstitutionName(), q)
                || containsIgnoreCase(f.getSubject(), q)
                || containsIgnoreCase(f.getMessage(), q);
    }

    private boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    private String resolveSenderName(StarPrincipal principal) {
        String first = principal.firstName() != null ? principal.firstName().trim() : "";
        String last = principal.lastName() != null ? principal.lastName().trim() : "";
        String full = (first + " " + last).trim();
        if (!full.isEmpty()) {
            return full;
        }
        return principal.email() != null ? principal.email() : "STAR PLATFORM User";
    }

    private String resolvePrimaryRole(StarPrincipal principal) {
        if (principal.superAdmin()) {
            return "SUPER_ADMIN";
        }
        if (principal.roles() != null && !principal.roles().isEmpty()) {
            return principal.roles().get(0).trim().toUpperCase(Locale.ROOT).replaceFirst("^ROLE_", "");
        }
        return "USER";
    }

    private String resolveInstitutionName(UUID institutionId) {
        if (institutionId == null) {
            return "Platform";
        }
        return institutionRepository.findById(institutionId)
                .map(Institution::getInstitutionName)
                .orElse(null);
    }

    private String generateReferenceNumber() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "FB-" + Year.now().getValue() + "-" + token;
    }
}
