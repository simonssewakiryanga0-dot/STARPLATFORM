package com.starplatform.modules.grading.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "assessment_components")
public class AssessmentComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "institution_id", nullable = false)
    private UUID institutionId;

    @Column(name = "subject_id", nullable = false)
    private UUID subjectId;

    @Column(name = "academic_period_id", nullable = false)
    private UUID academicPeriodId;

    @Column(name = "component_name", nullable = false, length = 150)
    private String componentName;

    @Column(name = "weighting_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightingPercentage;

    @Column(name = "maximum_marks", nullable = false, precision = 8, scale = 2)
    private BigDecimal maximumMarks;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public UUID getInstitutionId() { return institutionId; }
    public void setInstitutionId(UUID institutionId) { this.institutionId = institutionId; }
    public UUID getSubjectId() { return subjectId; }
    public void setSubjectId(UUID subjectId) { this.subjectId = subjectId; }
    public UUID getAcademicPeriodId() { return academicPeriodId; }
    public void setAcademicPeriodId(UUID academicPeriodId) { this.academicPeriodId = academicPeriodId; }
    public String getComponentName() { return componentName; }
    public void setComponentName(String componentName) { this.componentName = componentName; }
    public BigDecimal getWeightingPercentage() { return weightingPercentage; }
    public void setWeightingPercentage(BigDecimal weightingPercentage) { this.weightingPercentage = weightingPercentage; }
    public BigDecimal getMaximumMarks() { return maximumMarks; }
    public void setMaximumMarks(BigDecimal maximumMarks) { this.maximumMarks = maximumMarks; }
    public Instant getCreatedAt() { return createdAt; }
}
