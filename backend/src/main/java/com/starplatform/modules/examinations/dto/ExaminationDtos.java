package com.starplatform.modules.examinations.dto;

import com.starplatform.modules.examinations.entity.Examination;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ExaminationDtos {

    private ExaminationDtos() {
    }

    public record CreateExaminationRequest(
            @NotNull UUID academicYearId,
            @NotNull UUID academicPeriodId,
            @NotNull UUID subjectId,
            UUID academicUnitId,
            @NotBlank @Size(max = 200) String examinationName,
            @Size(max = 50) String examinationType,
            Examination.ExaminationMode examinationMode,
            @DecimalMin("1.0") BigDecimal totalMarks,
            @DecimalMin("0.0") BigDecimal passMark,
            Instant startAt,
            Instant endAt,
            @Min(1) Integer durationMinutes,
            @Size(max = 150) String venue,
            String instructions
    ) {
    }

    public record ExaminationDto(
            UUID id,
            UUID academicYearId,
            UUID academicPeriodId,
            UUID subjectId,
            UUID academicUnitId,
            String examinationName,
            String examinationType,
            String examinationMode,
            BigDecimal totalMarks,
            BigDecimal passMark,
            Instant startAt,
            Instant endAt,
            Integer durationMinutes,
            String venue,
            String instructions,
            String status,
            Instant createdAt
    ) {
        public static ExaminationDto from(Examination e) {
            return new ExaminationDto(
                    e.getId(), e.getAcademicYearId(), e.getAcademicPeriodId(), e.getSubjectId(),
                    e.getAcademicUnitId(), e.getExaminationName(), e.getExaminationType(),
                    e.getExaminationMode().name(), e.getTotalMarks(), e.getPassMark(),
                    e.getStartAt(), e.getEndAt(), e.getDurationMinutes(), e.getVenue(),
                    e.getInstructions(), e.getStatus().name(), e.getCreatedAt()
            );
        }
    }
}
