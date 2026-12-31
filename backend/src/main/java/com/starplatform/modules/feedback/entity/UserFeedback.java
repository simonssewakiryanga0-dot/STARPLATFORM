package com.starplatform.modules.feedback.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Private feedback entry sent directly from any authenticated user to the Super Admin.
 * Protected by PostgreSQL Forced RLS so only the author and verified Super Admin sessions
 * can read or modify a row.
 */
@Entity
@Table(name = "user_feedback")
public class UserFeedback {

    public enum Category {
        SUGGESTION, BUG, FEATURE_REQUEST, COMPLAINT, PRAISE, OTHER
    }

    public enum Status {
        NEW, REVIEWED, PLANNED, RESOLVED, DISMISSED
    }

    public enum SourceClient {
        WEB, DESKTOP, MOBILE, API
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "reference_number", nullable = false, unique = true, length = 40)
    private String referenceNumber;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "institution_id")
    private UUID institutionId;

    @Column(name = "sender_name", nullable = false, length = 200)
    private String senderName;

    @Column(name = "sender_email", length = 255)
    private String senderEmail;

    @Column(name = "sender_role", nullable = false, length = 40)
    private String senderRole;

    @Column(name = "institution_name", length = 255)
    private String institutionName;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private Category category = Category.SUGGESTION;

    @Column(name = "rating")
    private Short rating;

    @Column(name = "subject", nullable = false, length = 200)
    private String subject;

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_client", nullable = false, length = 20)
    private SourceClient sourceClient = SourceClient.WEB;

    @Column(name = "page_url_or_screen", length = 255)
    private String pageUrlOrScreen;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.NEW;

    @Column(name = "super_admin_reply", columnDefinition = "TEXT")
    private String superAdminReply;

    @Column(name = "responded_by")
    private UUID respondedBy;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public String getReferenceNumber() { return referenceNumber; }
    public void setReferenceNumber(String referenceNumber) { this.referenceNumber = referenceNumber; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getInstitutionId() { return institutionId; }
    public void setInstitutionId(UUID institutionId) { this.institutionId = institutionId; }
    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName; }
    public String getSenderEmail() { return senderEmail; }
    public void setSenderEmail(String senderEmail) { this.senderEmail = senderEmail; }
    public String getSenderRole() { return senderRole; }
    public void setSenderRole(String senderRole) { this.senderRole = senderRole; }
    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }
    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }
    public Short getRating() { return rating; }
    public void setRating(Short rating) { this.rating = rating; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public SourceClient getSourceClient() { return sourceClient; }
    public void setSourceClient(SourceClient sourceClient) { this.sourceClient = sourceClient; }
    public String getPageUrlOrScreen() { return pageUrlOrScreen; }
    public void setPageUrlOrScreen(String pageUrlOrScreen) { this.pageUrlOrScreen = pageUrlOrScreen; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getSuperAdminReply() { return superAdminReply; }
    public void setSuperAdminReply(String superAdminReply) { this.superAdminReply = superAdminReply; }
    public UUID getRespondedBy() { return respondedBy; }
    public void setRespondedBy(UUID respondedBy) { this.respondedBy = respondedBy; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
