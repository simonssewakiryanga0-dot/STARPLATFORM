package com.starplatform.modules.grading.controller;

import com.starplatform.common.response.ApiResponse;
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
import com.starplatform.modules.grading.service.GradingService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Marks entry, grading schemes, and automated result calculation APIs (STAR-API-001 Section 14).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Grading & Results", description = "Grading schemes, marks entry, approvals, and automatic result calculation")
public class GradingController {

    private final GradingService gradingService;

    public GradingController(GradingService gradingService) {
        this.gradingService = gradingService;
    }

    @GetMapping("/grading-schemes")
    @Operation(summary = "List institutional grading schemes")
    public ResponseEntity<ApiResponse<List<GradingSchemeDto>>> listSchemes(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Grading schemes retrieved", gradingService.listSchemes(institutionId)));
    }

    @PostMapping("/grading-schemes")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create institutional grading scheme")
    public ResponseEntity<ApiResponse<GradingSchemeDto>> createScheme(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateGradingSchemeRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Grading scheme created", gradingService.createScheme(institutionId, request)));
    }

    @PostMapping("/grading-schemes/{id}/bands")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Add non-overlapping grade boundary band")
    public ResponseEntity<ApiResponse<GradingBandDto>> addBand(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody CreateGradingBandRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Grading band added", gradingService.addBand(institutionId, id, request)));
    }

    @GetMapping("/grading-schemes/{id}/bands")
    @Operation(summary = "List grade boundaries for a scheme")
    public ResponseEntity<ApiResponse<List<GradingBandDto>>> listBands(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Grading bands retrieved", gradingService.listBands(institutionId, id)));
    }

    @PostMapping("/assessment-components")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create weighted assessment component (e.g., Test 1 30%, Test 2 30%, Exam 40%)")
    public ResponseEntity<ApiResponse<AssessmentComponentDto>> createComponent(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAssessmentComponentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Assessment component created", gradingService.createComponent(institutionId, request)));
    }

    @PostMapping("/assessment-results")
    @PreAuthorize("hasAuthority('marks.enter')")
    @Operation(summary = "Enter student marks for an assessment component")
    public ResponseEntity<ApiResponse<AssessmentResultDto>> enterMarks(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody EnterMarksRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Marks saved", gradingService.enterMarks(institutionId, request, principal.userId())));
    }

    @PostMapping("/assessment-results/{id}/approve")
    @PreAuthorize("hasAuthority('marks.approve')")
    @Operation(summary = "Approve entered marks for grading")
    public ResponseEntity<ApiResponse<AssessmentResultDto>> approveMarks(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Marks approved", gradingService.approveMarks(institutionId, id, principal.userId())));
    }

    @PostMapping("/results/calculate")
    @PreAuthorize("hasAuthority('marks.approve')")
    @Operation(summary = "Run automated grading engine for a student's subject result")
    public ResponseEntity<ApiResponse<CalculatedResultDto>> calculateResult(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CalculateResultRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Result calculated successfully",
                gradingService.calculateSubjectResult(institutionId, request, principal.userId())
        ));
    }

    @PostMapping("/results/{id}/publish")
    @PreAuthorize("hasAuthority('results.publish')")
    @Operation(summary = "Publish calculated result to Student Portal")
    public ResponseEntity<ApiResponse<CalculatedResultDto>> publishResult(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Result published", gradingService.publishResult(institutionId, id, principal.userId())));
    }

    @GetMapping("/results")
    @PreAuthorize("hasAnyAuthority('marks.enter', 'marks.approve', 'results.publish', 'reportcard.generate', 'student.read')")
    @Operation(summary = "List calculated results for an academic period")
    public ResponseEntity<ApiResponse<List<CalculatedResultDto>>> listResults(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam UUID academicPeriodId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Results retrieved", gradingService.listResultsByPeriod(institutionId, academicPeriodId)));
    }
}
