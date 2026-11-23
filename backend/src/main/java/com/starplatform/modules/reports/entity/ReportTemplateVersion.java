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
@Table(name = "report_template_versions")
public class ReportTemplateVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber = 1;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt = Instant.now();

    public UUID getId() { return id; }
    public UUID getTemplateId() { return templateId; }
    public int getVersionNumber() { return versionNumber; }
    public Instant getPublishedAt() { return publishedAt; }
}
