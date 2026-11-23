package com.starplatform.modules.academic.dto;

import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.entity.UnitSubject;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class AcademicDtos {

    private AcademicDtos() {
    }

    public record CreateAcademicYearRequest(
            @NotBlank @Size(max = 50) String yearName,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            AcademicYear.Status status
    ) {
    }

    public record AcademicYearDto(
            UUID id,
            String yearName,
            LocalDate startDate,
            LocalDate endDate,
            String status
    ) {
        public static AcademicYearDto from(AcademicYear y) {
            return new AcademicYearDto(y.getId(), y.getYearName(), y.getStartDate(), y.getEndDate(), y.getStatus().name());
        }
    }

    public record CreateAcademicPeriodRequest(
            @NotNull UUID academicYearId,
            @NotBlank @Size(max = 100) String periodName,
            AcademicPeriod.PeriodType periodType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            AcademicPeriod.Status status
    ) {
    }

    public record AcademicPeriodDto(
            UUID id,
            UUID academicYearId,
            String periodName,
            String periodType,
            LocalDate startDate,
            LocalDate endDate,
            String status
    ) {
        public static AcademicPeriodDto from(AcademicPeriod p) {
            return new AcademicPeriodDto(p.getId(), p.getAcademicYearId(), p.getPeriodName(),
                    p.getPeriodType().name(), p.getStartDate(), p.getEndDate(), p.getStatus().name());
        }
    }

    public record CreateAcademicUnitRequest(
            UUID parentUnitId,
            @NotBlank @Size(max = 60) String unitCode,
            @NotBlank @Size(max = 200) String unitName,
            @NotNull AcademicUnit.UnitType unitType,
            @Size(max = 100) String academicLevel,
            @Size(max = 60) String streamName,
            @Min(1) Integer capacity,
            UUID classTeacherUserId,
            String description
    ) {
    }

    public record UpdateAcademicUnitRequest(
            @Size(max = 200) String unitName,
            @Size(max = 100) String academicLevel,
            @Size(max = 60) String streamName,
            @Min(1) Integer capacity,
            UUID classTeacherUserId,
            String description,
            AcademicUnit.Status status
    ) {
    }

    public record AcademicUnitDto(
            UUID id,
            UUID parentUnitId,
            String unitCode,
            String unitName,
            String unitType,
            String academicLevel,
            String streamName,
            Integer capacity,
            UUID classTeacherUserId,
            String description,
            String status
    ) {
        public static AcademicUnitDto from(AcademicUnit u) {
            return new AcademicUnitDto(
                    u.getId(), u.getParentUnitId(), u.getUnitCode(), u.getUnitName(),
                    u.getUnitType().name(), u.getAcademicLevel(), u.getStreamName(),
                    u.getCapacity(), u.getClassTeacherUserId(), u.getDescription(), u.getStatus().name()
            );
        }
    }

    public record CreateSubjectRequest(
            @NotBlank @Size(max = 60) String subjectCode,
            @NotBlank @Size(max = 200) String subjectName,
            Subject.SubjectType subjectType,
            Subject.Category category,
            @DecimalMin("0.0") BigDecimal creditUnits,
            @Min(1) Integer weeklyPeriods,
            @DecimalMin("1.0") BigDecimal maximumMarks,
            @DecimalMin("0.0") BigDecimal passMark,
            @DecimalMin("0.0") BigDecimal caWeightPercentage,
            @DecimalMin("0.0") BigDecimal examWeightPercentage,
            String description
    ) {
    }

    public record SubjectDto(
            UUID id,
            String subjectCode,
            String subjectName,
            String subjectType,
            String category,
            BigDecimal creditUnits,
            Integer weeklyPeriods,
            BigDecimal maximumMarks,
            BigDecimal passMark,
            BigDecimal caWeightPercentage,
            BigDecimal examWeightPercentage,
            String description,
            String status
    ) {
        public static SubjectDto from(Subject s) {
            return new SubjectDto(
                    s.getId(), s.getSubjectCode(), s.getSubjectName(), s.getSubjectType().name(),
                    s.getCategory().name(), s.getCreditUnits(), s.getWeeklyPeriods(),
                    s.getMaximumMarks(), s.getPassMark(), s.getCaWeightPercentage(),
                    s.getExamWeightPercentage(), s.getDescription(), s.getStatus().name()
            );
        }
    }

    public record AssignSubjectToUnitRequest(
            @NotNull UUID subjectId,
            @NotNull UUID academicYearId,
            boolean required
    ) {
    }

    public record UnitSubjectDto(
            UUID id,
            UUID academicUnitId,
            UUID subjectId,
            UUID academicYearId,
            boolean required
    ) {
        public static UnitSubjectDto from(UnitSubject us) {
            return new UnitSubjectDto(us.getId(), us.getAcademicUnitId(), us.getSubjectId(), us.getAcademicYearId(), us.isRequired());
        }
    }
}
