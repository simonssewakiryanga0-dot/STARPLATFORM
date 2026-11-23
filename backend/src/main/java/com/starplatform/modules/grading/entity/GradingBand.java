package com.starplatform.modules.grading.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "grading_bands")
public class GradingBand {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "grading_scheme_id", nullable = false)
    private UUID gradingSchemeId;

    @Column(name = "grade_label", nullable = false, length = 20)
    private String gradeLabel;

    @Column(name = "minimum_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal minimumPercentage;

    @Column(name = "maximum_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal maximumPercentage;

    @Column(name = "grade_points", precision = 5, scale = 2)
    private BigDecimal gradePoints;

    @Column(name = "grade_description", length = 150)
    private String gradeDescription;

    public UUID getId() { return id; }
    public UUID getGradingSchemeId() { return gradingSchemeId; }
    public void setGradingSchemeId(UUID gradingSchemeId) { this.gradingSchemeId = gradingSchemeId; }
    public String getGradeLabel() { return gradeLabel; }
    public void setGradeLabel(String gradeLabel) { this.gradeLabel = gradeLabel; }
    public BigDecimal getMinimumPercentage() { return minimumPercentage; }
    public void setMinimumPercentage(BigDecimal minimumPercentage) { this.minimumPercentage = minimumPercentage; }
    public BigDecimal getMaximumPercentage() { return maximumPercentage; }
    public void setMaximumPercentage(BigDecimal maximumPercentage) { this.maximumPercentage = maximumPercentage; }
    public BigDecimal getGradePoints() { return gradePoints; }
    public void setGradePoints(BigDecimal gradePoints) { this.gradePoints = gradePoints; }
    public String getGradeDescription() { return gradeDescription; }
    public void setGradeDescription(String gradeDescription) { this.gradeDescription = gradeDescription; }

    public boolean contains(BigDecimal score) {
        return score.compareTo(minimumPercentage) >= 0 && score.compareTo(maximumPercentage) <= 0;
    }
}
