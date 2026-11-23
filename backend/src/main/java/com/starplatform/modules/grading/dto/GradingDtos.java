package com.starplatform.modules.grading.dto;

import com.starplatform.modules.grading.entity.AssessmentComponent;
import com.starplatform.modules.grading.entity.AssessmentResult;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.entity.GradingBand;
import com.starplatform.modules.grading.entity.GradingScheme;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class GradingDtos {

    private GradingDtos() {
    }

    public record CreateGradingSchemeRequest(
            @NotBlank @Size(max = 150) String schemeName,
            @Size(max = 100) String academicLevel,
            LocalDate effectiveFrom
    ) {
    }

    public record GradingSchemeDto(
            UUID id, String schemeName, String academicLevel, int versionNumber, LocalDate effectiveFrom, String status
    ) {
        public static GradingSchemeDto from(GradingScheme s) {
            return new GradingSchemeDto(s.getId(), s.getSchemeName(), s.getAcademicLevel(),
                    s.getVersionNumber(), s.getEffectiveFrom(), s.getStatus().name());
        }
    }

    public record CreateGradingBandRequest(
            @NotBlank @Size(max = 20) String gradeLabel,
            @NotNull @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal minimumPercentage,
            @NotNull @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal maximumPercentage,
            @DecimalMin("0.00") BigDecimal gradePoints,
            @Size(max = 150) String gradeDescription
    ) {
    }

    public record GradingBandDto(
            UUID id, String gradeLabel, BigDecimal minimumPercentage, BigDecimal maximumPercentage,
            BigDecimal gradePoints, String gradeDescription
    ) {
        public static GradingBandDto from(GradingBand b) {
            return new GradingBandDto(b.getId(), b.getGradeLabel(), b.getMinimumPercentage(),
                    b.getMaximumPercentage(), b.getGradePoints(), b.getGradeDescription());
        }
    }

    public record CreateAssessmentComponentRequest(
            @NotNull UUID subjectId,
            @NotNull UUID academicPeriodId,
            @NotBlank @Size(max = 150) String componentName,
            @NotNull @DecimalMin("0.01") @DecimalMax("100.00") BigDecimal weightingPercentage,
            @NotNull @DecimalMin("1.00") BigDecimal maximumMarks
    ) {
    }

    public record AssessmentComponentDto(
            UUID id, UUID subjectId, UUID academicPeriodId, String componentName,
            BigDecimal weightingPercentage, BigDecimal maximumMarks
    ) {
        public static AssessmentComponentDto from(AssessmentComponent c) {
            return new AssessmentComponentDto(c.getId(), c.getSubjectId(), c.getAcademicPeriodId(),
                    c.getComponentName(), c.getWeightingPercentage(), c.getMaximumMarks());
        }
    }

    public record EnterMarksRequest(
            @NotNull UUID enrollmentId,
            @NotNull UUID assessmentComponentId,
            UUID examinationId,
            @NotNull @DecimalMin("0.00") BigDecimal marksObtained,
            @Size(max = 255) String remarks
    ) {
    }

    public record AssessmentResultDto(
            UUID id, UUID enrollmentId, UUID assessmentComponentId, BigDecimal marksObtained,
            BigDecimal maximumMarks, String remarks, String status, Instant enteredAt, Instant approvedAt
    ) {
        public static AssessmentResultDto from(AssessmentResult r) {
            return new AssessmentResultDto(r.getId(), r.getEnrollmentId(), r.getAssessmentComponentId(),
                    r.getMarksObtained(), r.getMaximumMarks(), r.getRemarks(), r.getStatus().name(),
                    r.getEnteredAt(), r.getApprovedAt());
        }
    }

    public record CalculateResultRequest(
            @NotNull UUID enrollmentId,
            @NotNull UUID subjectId,
            @NotNull UUID academicPeriodId,
            @NotNull UUID gradingSchemeId
    ) {
    }

    public record CalculatedResultDto(
            UUID id, UUID enrollmentId, UUID subjectId, UUID academicPeriodId, UUID gradingSchemeId,
            BigDecimal totalScore, String gradeLabel, BigDecimal gradePoints, String remarks,
            int calculationVersion, String status, Instant calculatedAt
    ) {
        public static CalculatedResultDto from(CalculatedResult r) {
            return new CalculatedResultDto(
                    r.getId(), r.getEnrollmentId(), r.getSubjectId(), r.getAcademicPeriodId(),
                    r.getGradingSchemeId(), r.getTotalScore(), r.getGradeLabel(), r.getGradePoints(),
                    r.getRemarks(), r.getCalculationVersion(), r.getStatus().name(), r.getCalculatedAt()
            );
        }
    }
}
