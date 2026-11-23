package com.starplatform.modules.grading.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentComponentDto;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentResultDto;
import com.starplatform.modules.grading.dto.GradingDtos.CalculateResultRequest;
import com.starplatform.modules.grading.dto.GradingDtos.CalculatedResultDto;
import com.starplatform.modules.grading.dto.GradingDtos.CreateAssessmentComponentRequest;
import com.starplatform.modules.grading.dto.GradingDtos.CreateGradingBandRequest;
import com.starplatform.modules.grading.dto.GradingDtos.CreateGradingSchemeRequest;
import com.starplatform.modules.grading.dto.GradingDtos.EnterMarksRequest;
import com.starplatform.modules.grading.dto.GradingDtos.GradingBandDto;
import com.starplatform.modules.grading.dto.GradingDtos.GradingSchemeDto;
import com.starplatform.modules.grading.entity.AssessmentComponent;
import com.starplatform.modules.grading.entity.AssessmentResult;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.entity.GradingBand;
import com.starplatform.modules.grading.entity.GradingScheme;
import com.starplatform.modules.grading.repository.AssessmentComponentRepository;
import com.starplatform.modules.grading.repository.AssessmentResultRepository;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.grading.repository.GradingBandRepository;
import com.starplatform.modules.grading.repository.GradingSchemeRepository;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Automated Assessment & Grading Engine (STAR-API-001 Section 14).
 * Enforces DBR05 (marks <= max), DBR07 (non-overlapping grade bands), weighted calculation,
 * approval workflows, and full audit trail.
 */
@Service
public class GradingService {

    private final GradingSchemeRepository schemeRepository;
    private final GradingBandRepository bandRepository;
    private final AssessmentComponentRepository componentRepository;
    private final AssessmentResultRepository resultRepository;
    private final CalculatedResultRepository calculatedResultRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AuditService auditService;

    public GradingService(
            GradingSchemeRepository schemeRepository,
            GradingBandRepository bandRepository,
            AssessmentComponentRepository componentRepository,
            AssessmentResultRepository resultRepository,
            CalculatedResultRepository calculatedResultRepository,
            EnrollmentRepository enrollmentRepository,
            AuditService auditService
    ) {
        this.schemeRepository = schemeRepository;
        this.bandRepository = bandRepository;
        this.componentRepository = componentRepository;
        this.resultRepository = resultRepository;
        this.calculatedResultRepository = calculatedResultRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.auditService = auditService;
    }

    @Transactional
    public GradingSchemeDto createScheme(UUID institutionId, CreateGradingSchemeRequest req) {
        GradingScheme scheme = new GradingScheme();
        scheme.setInstitutionId(institutionId);
        scheme.setSchemeName(req.schemeName().trim());
        scheme.setAcademicLevel(req.academicLevel());
        scheme.setEffectiveFrom(req.effectiveFrom() != null ? req.effectiveFrom() : LocalDate.now());
        scheme.setStatus(GradingScheme.Status.ACTIVE);
        return GradingSchemeDto.from(schemeRepository.save(scheme));
    }

    @Transactional(readOnly = true)
    public List<GradingSchemeDto> listSchemes(UUID institutionId) {
        return schemeRepository.findAllByInstitutionIdOrderByCreatedAtDesc(institutionId)
                .stream().map(GradingSchemeDto::from).toList();
    }

    @Transactional
    public GradingBandDto addBand(UUID institutionId, UUID schemeId, CreateGradingBandRequest req) {
        schemeRepository.findByIdAndInstitutionId(schemeId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("GRADING_SCHEME_NOT_FOUND", "Grading scheme not found"));

        if (req.minimumPercentage().compareTo(req.maximumPercentage()) > 0) {
            throw new BusinessValidationException("INVALID_BAND_RANGE", "Minimum percentage cannot exceed maximum percentage");
        }

        // DBR07: Prevent overlapping grade boundaries
        List<GradingBand> existing = bandRepository.findAllByGradingSchemeIdOrderByMinimumPercentageDesc(schemeId);
        for (GradingBand band : existing) {
            boolean overlaps = req.minimumPercentage().compareTo(band.getMaximumPercentage()) <= 0
                    && req.maximumPercentage().compareTo(band.getMinimumPercentage()) >= 0;
            if (overlaps) {
                throw new BusinessValidationException(
                        "OVERLAPPING_GRADE_BAND",
                        "Grade boundary overlaps with existing band " + band.getGradeLabel()
                                + " (" + band.getMinimumPercentage() + "% - " + band.getMaximumPercentage() + "%)"
                );
            }
        }

        GradingBand band = new GradingBand();
        band.setGradingSchemeId(schemeId);
        band.setGradeLabel(req.gradeLabel().trim().toUpperCase());
        band.setMinimumPercentage(req.minimumPercentage());
        band.setMaximumPercentage(req.maximumPercentage());
        band.setGradePoints(req.gradePoints());
        band.setGradeDescription(req.gradeDescription());
        return GradingBandDto.from(bandRepository.save(band));
    }

    @Transactional(readOnly = true)
    public List<GradingBandDto> listBands(UUID institutionId, UUID schemeId) {
        schemeRepository.findByIdAndInstitutionId(schemeId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("GRADING_SCHEME_NOT_FOUND", "Grading scheme not found"));
        return bandRepository.findAllByGradingSchemeIdOrderByMinimumPercentageDesc(schemeId)
                .stream().map(GradingBandDto::from).toList();
    }

    @Transactional
    public AssessmentComponentDto createComponent(UUID institutionId, CreateAssessmentComponentRequest req) {
        AssessmentComponent comp = new AssessmentComponent();
        comp.setInstitutionId(institutionId);
        comp.setSubjectId(req.subjectId());
        comp.setAcademicPeriodId(req.academicPeriodId());
        comp.setComponentName(req.componentName().trim());
        comp.setWeightingPercentage(req.weightingPercentage());
        comp.setMaximumMarks(req.maximumMarks());
        return AssessmentComponentDto.from(componentRepository.save(comp));
    }

    @Transactional
    public AssessmentResultDto enterMarks(UUID institutionId, EnterMarksRequest req, UUID actorUserId) {
        enrollmentRepository.findByIdAndInstitutionId(req.enrollmentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ENROLLMENT_NOT_FOUND", "Student enrollment not found in this school"));

        AssessmentComponent component = componentRepository.findByIdAndInstitutionId(req.assessmentComponentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("COMPONENT_NOT_FOUND", "Assessment component not found"));

        // DBR05: Strict mark bounds validation
        if (req.marksObtained().compareTo(BigDecimal.ZERO) < 0
                || req.marksObtained().compareTo(component.getMaximumMarks()) > 0) {
            throw new BusinessValidationException(
                    "MARKS_OUT_OF_RANGE",
                    "Marks must be between 0 and " + component.getMaximumMarks()
            );
        }

        AssessmentResult result = resultRepository
                .findByEnrollmentIdAndAssessmentComponentId(req.enrollmentId(), req.assessmentComponentId())
                .orElseGet(() -> {
                    AssessmentResult created = new AssessmentResult();
                    created.setInstitutionId(institutionId);
                    created.setEnrollmentId(req.enrollmentId());
                    created.setAssessmentComponentId(req.assessmentComponentId());
                    return created;
                });

        if (result.getStatus() == AssessmentResult.Status.APPROVED) {
            throw new BusinessValidationException("MARKS_ALREADY_APPROVED", "Approved marks cannot be overwritten directly");
        }

        result.setExaminationId(req.examinationId());
        result.setMarksObtained(req.marksObtained());
        result.setMaximumMarks(component.getMaximumMarks());
        result.setRemarks(req.remarks());
        result.setEnteredBy(actorUserId);
        result.setEnteredAt(Instant.now());
        result.setStatus(AssessmentResult.Status.DRAFT);

        AssessmentResult saved = resultRepository.save(result);
        auditService.record(institutionId, actorUserId, "MARKS_ENTERED", "AssessmentResult",
                saved.getId(), AuditLog.AuditLevel.INFO, "Entered marks: " + saved.getMarksObtained() + "/" + saved.getMaximumMarks(),
                null, Map.of("marksObtained", saved.getMarksObtained(), "maximumMarks", saved.getMaximumMarks()));
        return AssessmentResultDto.from(saved);
    }

    @Transactional
    public AssessmentResultDto approveMarks(UUID institutionId, UUID resultId, UUID actorUserId) {
        AssessmentResult result = resultRepository.findByIdAndInstitutionId(resultId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ASSESSMENT_RESULT_NOT_FOUND", "Assessment marks record not found"));
        result.setStatus(AssessmentResult.Status.APPROVED);
        result.setApprovedBy(actorUserId);
        result.setApprovedAt(Instant.now());
        AssessmentResult saved = resultRepository.save(result);

        auditService.record(institutionId, actorUserId, "MARKS_APPROVED", "AssessmentResult",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Approved marks entry", null, null);
        return AssessmentResultDto.from(saved);
    }

    /**
     * Automated Grading Engine:
     * Aggregates all approved weighted assessment components for a student's subject in an academic period,
     * computes the final weighted percentage (0-100), matches the institutional GradingScheme & GradingBand,
     * and stores a versioned, reproducible CalculatedResult.
     */
    @Transactional
    public CalculatedResultDto calculateSubjectResult(UUID institutionId, CalculateResultRequest req, UUID actorUserId) {
        GradingScheme scheme = schemeRepository.findByIdAndInstitutionId(req.gradingSchemeId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("GRADING_SCHEME_NOT_FOUND", "Grading scheme not found"));

        List<GradingBand> bands = bandRepository.findAllByGradingSchemeIdOrderByMinimumPercentageDesc(scheme.getId());
        if (bands.isEmpty()) {
            throw new BusinessValidationException("NO_GRADING_BANDS", "Grading scheme has no grade boundaries configured");
        }

        List<AssessmentComponent> components = componentRepository
                .findAllByInstitutionIdAndSubjectIdAndAcademicPeriodId(institutionId, req.subjectId(), req.academicPeriodId());
        if (components.isEmpty()) {
            throw new BusinessValidationException("NO_ASSESSMENT_COMPONENTS", "No assessment components configured for this subject and period");
        }

        Map<UUID, AssessmentComponent> componentMap = components.stream()
                .collect(Collectors.toMap(AssessmentComponent::getId, Function.identity()));

        List<AssessmentResult> results = resultRepository.findAllByInstitutionIdAndEnrollmentIdAndAssessmentComponentIdIn(
                institutionId, req.enrollmentId(), components.stream().map(AssessmentComponent::getId).toList()
        );

        List<AssessmentResult> approvedResults = results.stream()
                .filter(r -> r.getStatus() == AssessmentResult.Status.APPROVED)
                .toList();

        if (approvedResults.isEmpty()) {
            throw new BusinessValidationException("NO_APPROVED_MARKS", "No approved marks exist yet to calculate results");
        }

        BigDecimal weightedScoreSum = BigDecimal.ZERO;
        BigDecimal totalWeight = BigDecimal.ZERO;

        for (AssessmentResult ar : approvedResults) {
            AssessmentComponent comp = componentMap.get(ar.getAssessmentComponentId());
            if (comp == null) continue;
            // (marksObtained / maximumMarks) * weightingPercentage
            BigDecimal contribution = ar.getMarksObtained()
                    .multiply(comp.getWeightingPercentage())
                    .divide(ar.getMaximumMarks(), 4, RoundingMode.HALF_UP);
            weightedScoreSum = weightedScoreSum.add(contribution);
            totalWeight = totalWeight.add(comp.getWeightingPercentage());
        }

        // Normalize to 0..100 scale if partial weights were assessed
        BigDecimal finalPercentage = totalWeight.compareTo(BigDecimal.ZERO) > 0
                ? weightedScoreSum.multiply(new BigDecimal("100")).divide(totalWeight, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        GradingBand matchedBand = bands.stream()
                .filter(b -> b.contains(finalPercentage))
                .findFirst()
                .orElseThrow(() -> new BusinessValidationException(
                        "NO_MATCHING_GRADE_BAND",
                        "Calculated score " + finalPercentage + "% does not fall into any grading band"
                ));

        CalculatedResult calc = calculatedResultRepository
                .findByEnrollmentIdAndSubjectIdAndAcademicPeriodId(req.enrollmentId(), req.subjectId(), req.academicPeriodId())
                .map(existing -> {
                    existing.setCalculationVersion(existing.getCalculationVersion() + 1);
                    return existing;
                })
                .orElseGet(() -> {
                    CalculatedResult created = new CalculatedResult();
                    created.setInstitutionId(institutionId);
                    created.setEnrollmentId(req.enrollmentId());
                    created.setSubjectId(req.subjectId());
                    created.setAcademicPeriodId(req.academicPeriodId());
                    created.setCalculationVersion(1);
                    return created;
                });

        calc.setGradingSchemeId(scheme.getId());
        calc.setTotalScore(finalPercentage);
        calc.setGradeLabel(matchedBand.getGradeLabel());
        calc.setGradePoints(matchedBand.getGradePoints());
        calc.setRemarks(matchedBand.getGradeDescription());
        calc.setStatus(CalculatedResult.Status.CALCULATED);
        calc.setCalculatedAt(Instant.now());

        CalculatedResult saved = calculatedResultRepository.save(calc);
        auditService.record(institutionId, actorUserId, "RESULT_CALCULATED", "CalculatedResult",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Calculated final score " + finalPercentage + "% (" + matchedBand.getGradeLabel() + ")",
                null, Map.of("totalScore", finalPercentage, "grade", matchedBand.getGradeLabel()));
        return CalculatedResultDto.from(saved);
    }

    @Transactional
    public CalculatedResultDto publishResult(UUID institutionId, UUID resultId, UUID actorUserId) {
        CalculatedResult calc = calculatedResultRepository.findByIdAndInstitutionId(resultId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("RESULT_NOT_FOUND", "Calculated result not found"));
        calc.setStatus(CalculatedResult.Status.PUBLISHED);
        CalculatedResult saved = calculatedResultRepository.save(calc);
        auditService.record(institutionId, actorUserId, "RESULT_PUBLISHED", "CalculatedResult",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Published student subject result", null, null);
        return CalculatedResultDto.from(saved);
    }

    @Transactional(readOnly = true)
    public List<CalculatedResultDto> listResultsByPeriod(UUID institutionId, UUID academicPeriodId) {
        return calculatedResultRepository.findAllByInstitutionIdAndAcademicPeriodId(institutionId, academicPeriodId)
                .stream().map(CalculatedResultDto::from).toList();
    }
}
