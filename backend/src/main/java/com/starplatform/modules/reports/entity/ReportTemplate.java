package com.starplatform.modules.reports.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "report_templates")
public class ReportTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "institution_id")
    private UUID institutionId;

    @Column(name = "template_code", nullable = false, unique = true, length = 60)
    private String templateCode;

    @Column(name = "template_name", nullable = false, length = 200)
    private String templateName;

    @Column(name = "template_category", nullable = false, length = 60)
    private String templateCategory = "GENERAL";

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "owner_type", nullable = false, length = 30)
    private String ownerType = "PLATFORM";

    @Column(name = "status", nullable = false, length = 30)
    private String status = "PUBLISHED";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public UUID getInstitutionId() { return institutionId; }
    public String getTemplateCode() { return templateCode; }
    public String getTemplateName() { return templateName; }
    public String getTemplateCategory() { return templateCategory; }
    public String getDescription() { return description; }
    public String getOwnerType() { return ownerType; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
