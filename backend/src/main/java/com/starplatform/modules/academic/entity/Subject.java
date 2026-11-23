package com.starplatform.modules.academic.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subjects")
public class Subject {

    public enum SubjectType {
        SUBJECT, COURSE, MODULE
    }

    public enum Category {
        CORE, ELECTIVE, OPTIONAL
    }

    public enum Status {
        ACTIVE, INACTIVE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "institution_id", nullable = false)
    private UUID institutionId;

    @Column(name = "subject_code", nullable = false, length = 60)
    private String subjectCode;

    @Column(name = "subject_name", nullable = false, length = 200)
    private String subjectName;

    @Enumerated(EnumType.STRING)
    @Column(name = "subject_type", nullable = false, length = 40)
    private SubjectType subjectType = SubjectType.SUBJECT;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private Category category = Category.CORE;

    @Column(name = "credit_units", precision = 6, scale = 2)
    private BigDecimal creditUnits;

    @Column(name = "weekly_periods")
    private Integer weeklyPeriods;

    @Column(name = "maximum_marks", nullable = false, precision = 8, scale = 2)
    private BigDecimal maximumMarks = new BigDecimal("100.00");

    @Column(name = "pass_mark", nullable = false, precision = 8, scale = 2)
    private BigDecimal passMark = new BigDecimal("50.00");

    @Column(name = "ca_weight_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal caWeightPercentage = new BigDecimal("40.00");

    @Column(name = "exam_weight_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal examWeightPercentage = new BigDecimal("60.00");

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private Status status = Status.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public UUID getInstitutionId() { return institutionId; }
    public void setInstitutionId(UUID institutionId) { this.institutionId = institutionId; }
    public String getSubjectCode() { return subjectCode; }
    public void setSubjectCode(String subjectCode) { this.subjectCode = subjectCode; }
    public String getSubjectName() { return subjectName; }
    public void setSubjectName(String subjectName) { this.subjectName = subjectName; }
    public SubjectType getSubjectType() { return subjectType; }
    public void setSubjectType(SubjectType subjectType) { this.subjectType = subjectType; }
    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }
    public BigDecimal getCreditUnits() { return creditUnits; }
    public void setCreditUnits(BigDecimal creditUnits) { this.creditUnits = creditUnits; }
    public Integer getWeeklyPeriods() { return weeklyPeriods; }
    public void setWeeklyPeriods(Integer weeklyPeriods) { this.weeklyPeriods = weeklyPeriods; }
    public BigDecimal getMaximumMarks() { return maximumMarks; }
    public void setMaximumMarks(BigDecimal maximumMarks) { this.maximumMarks = maximumMarks; }
    public BigDecimal getPassMark() { return passMark; }
    public void setPassMark(BigDecimal passMark) { this.passMark = passMark; }
    public BigDecimal getCaWeightPercentage() { return caWeightPercentage; }
    public void setCaWeightPercentage(BigDecimal caWeightPercentage) { this.caWeightPercentage = caWeightPercentage; }
    public BigDecimal getExamWeightPercentage() { return examWeightPercentage; }
    public void setExamWeightPercentage(BigDecimal examWeightPercentage) { this.examWeightPercentage = examWeightPercentage; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}
