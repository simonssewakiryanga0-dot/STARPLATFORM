package com.starplatform.modules.feedback.dto;

import com.starplatform.modules.feedback.entity.UserFeedback;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class FeedbackDtos {

    private FeedbackDtos() {
    }

    public record SubmitFeedbackRequest(
            @NotNull UserFeedback.Category category,
            @Min(1) @Max(5) Integer rating,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 4000) String message,
            UserFeedback.SourceClient sourceClient,
            @Size(max = 255) String pageUrlOrScreen
    ) {
    }

    public record RespondFeedbackRequest(
            @NotNull UserFeedback.Status status,
            @Size(max = 4000) String superAdminReply
    ) {
    }

    public record FeedbackDto(
            UUID id,
            String referenceNumber,
            UUID userId,
            UUID institutionId,
            String senderName,
            String senderEmail,
            String senderRole,
            String institutionName,
            UserFeedback.Category category,
            Integer rating,
            String subject,
            String message,
            UserFeedback.SourceClient sourceClient,
            String pageUrlOrScreen,
            UserFeedback.Status status,
            String superAdminReply,
            UUID respondedBy,
            Instant respondedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static FeedbackDto fromEntity(UserFeedback f) {
            return new FeedbackDto(
                    f.getId(),
                    f.getReferenceNumber(),
                    f.getUserId(),
                    f.getInstitutionId(),
                    f.getSenderName(),
                    f.getSenderEmail(),
                    f.getSenderRole(),
                    f.getInstitutionName(),
                    f.getCategory(),
                    f.getRating() != null ? f.getRating().intValue() : null,
                    f.getSubject(),
                    f.getMessage(),
                    f.getSourceClient(),
                    f.getPageUrlOrScreen(),
                    f.getStatus(),
                    f.getSuperAdminReply(),
                    f.getRespondedBy(),
                    f.getRespondedAt(),
                    f.getCreatedAt(),
                    f.getUpdatedAt()
            );
        }
    }

    public record FeedbackSummaryDto(
            long total,
            long newCount,
            long reviewedCount,
            long plannedCount,
            long resolvedCount,
            long dismissedCount,
            double averageRating,
            long ratedCount,
            Map<Integer, Long> ratingBreakdown
    ) {
    }
}
