package com.starplatform.modules.grading;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.grading.dto.GradingDtos.CalculateResultRequest;
import com.starplatform.modules.grading.dto.GradingDtos.CalculatedResultDto;
import com.starplatform.modules.grading.dto.GradingDtos.CreateGradingBandRequest;
import com.starplatform.modules.grading.dto.GradingDtos.EnterMarksRequest;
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
import com.starplatform.modules.grading.service.GradingService;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GradingServiceTest {

    @Mock private GradingSchemeRepository schemeRepository;
    @Mock private GradingBandRepository bandRepository;
    @Mock private AssessmentComponentRepository componentRepository;
    @Mock private AssessmentResultRepository resultRepository;
    @Mock private CalculatedResultRepository calculatedResultRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private AuditService auditService;

    private GradingService gradingService;

    @BeforeEach
    void setUp() {
        gradingService = new GradingService(
                schemeRepository, bandRepository, componentRepository,
                resultRepository, calculatedResultRepository, enrollmentRepository, auditService
        );
    }

    @Test
    void enterMarksRejectsMarksExceedingMaximum() {
        UUID instId = UUID.randomUUID();
        UUID enrollId = UUID.randomUUID();
        UUID compId = UUID.randomUUID();

        AssessmentComponent test1 = new AssessmentComponent();
        test1.setMaximumMarks(new BigDecimal("30.00"));

        when(enrollmentRepository.findByIdAndInstitutionId(enrollId, instId)).thenReturn(Optional.of(new Enrollment()));
        when(componentRepository.findByIdAndInstitutionId(compId, instId)).thenReturn(Optional.of(test1));

        EnterMarksRequest req = new EnterMarksRequest(enrollId, compId, null, new BigDecimal("35.00"), null);
        assertThatThrownBy(() -> gradingService.enterMarks(instId, req, UUID.randomUUID()))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("between 0 and 30.00");
    }

    @Test
    void addBandRejectsOverlappingPercentageBoundaries() {
        UUID instId = UUID.randomUUID();
        UUID schemeId = UUID.randomUUID();

        GradingBand existingA = new GradingBand();
        existingA.setGradeLabel("A");
        existingA.setMinimumPercentage(new BigDecimal("80.00"));
        existingA.setMaximumPercentage(new BigDecimal("100.00"));

        when(schemeRepository.findByIdAndInstitutionId(schemeId, instId)).thenReturn(Optional.of(new GradingScheme()));
        when(bandRepository.findAllByGradingSchemeIdOrderByMinimumPercentageDesc(schemeId)).thenReturn(List.of(existingA));

        CreateGradingBandRequest overlappingB = new CreateGradingBandRequest(
                "B", new BigDecimal("70.00"), new BigDecimal("85.00"), new BigDecimal("4.00"), "Very Good"
        );

        assertThatThrownBy(() -> gradingService.addBand(instId, schemeId, overlappingB))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("overlaps");
    }

    @Test
    void automatedGradingEngineComputesWeightedTotalAndAssignsGrade() {
        UUID instId = UUID.randomUUID();
        UUID enrollId = UUID.randomUUID();
        UUID subjectId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID schemeId = UUID.randomUUID();
        UUID comp1Id = UUID.randomUUID();
        UUID comp2Id = UUID.randomUUID();
        UUID comp3Id = UUID.randomUUID();

        GradingScheme scheme = new GradingScheme();
        ReflectionTestUtils.setField(scheme, "id", schemeId);

        GradingBand bandA = new GradingBand();
        bandA.setGradeLabel("A");
        bandA.setMinimumPercentage(new BigDecimal("80.00"));
        bandA.setMaximumPercentage(new BigDecimal("100.00"));
        bandA.setGradePoints(new BigDecimal("5.00"));
        bandA.setGradeDescription("Excellent");

        // Matches mockup: Test 1 (30%) = 28/30, Test 2 (30%) = 30/30, Exam (40%) = 38/40 -> 96.00% -> A
        AssessmentComponent c1 = component(comp1Id, "30.00", "30.00");
        AssessmentComponent c2 = component(comp2Id, "30.00", "30.00");
        AssessmentComponent c3 = component(comp3Id, "40.00", "40.00");

        AssessmentResult r1 = approvedMark(comp1Id, "28.00", "30.00");
        AssessmentResult r2 = approvedMark(comp2Id, "30.00", "30.00");
        AssessmentResult r3 = approvedMark(comp3Id, "38.00", "40.00");

        when(schemeRepository.findByIdAndInstitutionId(schemeId, instId)).thenReturn(Optional.of(scheme));
        when(bandRepository.findAllByGradingSchemeIdOrderByMinimumPercentageDesc(schemeId)).thenReturn(List.of(bandA));
        when(componentRepository.findAllByInstitutionIdAndSubjectIdAndAcademicPeriodId(instId, subjectId, periodId))
                .thenReturn(List.of(c1, c2, c3));
        when(resultRepository.findAllByInstitutionIdAndEnrollmentIdAndAssessmentComponentIdIn(
                instId, enrollId, List.of(comp1Id, comp2Id, comp3Id)))
                .thenReturn(List.of(r1, r2, r3));
        when(calculatedResultRepository.findByEnrollmentIdAndSubjectIdAndAcademicPeriodId(enrollId, subjectId, periodId))
                .thenReturn(Optional.empty());
        when(calculatedResultRepository.save(any(CalculatedResult.class))).thenAnswer(inv -> inv.getArgument(0));

        CalculatedResultDto calculated = gradingService.calculateSubjectResult(
                instId, new CalculateResultRequest(enrollId, subjectId, periodId, schemeId), UUID.randomUUID()
        );

        assertThat(calculated.totalScore()).isEqualByComparingTo(new BigDecimal("96.00"));
        assertThat(calculated.gradeLabel()).isEqualTo("A");
        assertThat(calculated.gradePoints()).isEqualByComparingTo(new BigDecimal("5.00"));
        assertThat(calculated.remarks()).isEqualTo("Excellent");
    }

    private AssessmentComponent component(UUID id, String weight, String max) {
        AssessmentComponent c = new AssessmentComponent();
        ReflectionTestUtils.setField(c, "id", id);
        c.setWeightingPercentage(new BigDecimal(weight));
        c.setMaximumMarks(new BigDecimal(max));
        return c;
    }

    private AssessmentResult approvedMark(UUID compId, String obtained, String max) {
        AssessmentResult r = new AssessmentResult();
        r.setAssessmentComponentId(compId);
        r.setMarksObtained(new BigDecimal(obtained));
        r.setMaximumMarks(new BigDecimal(max));
        r.setStatus(AssessmentResult.Status.APPROVED);
        return r;
    }
}
