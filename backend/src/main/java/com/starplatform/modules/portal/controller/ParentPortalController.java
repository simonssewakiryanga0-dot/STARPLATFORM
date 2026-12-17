package com.starplatform.modules.portal.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPaymentResultDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPortalOverviewDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.SubmitParentPaymentRequest;
import com.starplatform.modules.portal.service.ParentPortalService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

import java.util.UUID;

/**
 * Strictly parent-scoped endpoints for the Parent Portal (/api/v1/portal/parent/me*).
 * Parent identity is derived exclusively from the authenticated JWT principal.
 */
@RestController
@RequestMapping("/api/v1/portal/parent")
@Tag(name = "Parent Portal", description = "JWT-scoped self-service endpoints for signed-in parents and guardians")
public class ParentPortalController {

    private final ParentPortalService parentPortalService;

    public ParentPortalController(ParentPortalService parentPortalService) {
        this.parentPortalService = parentPortalService;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('PARENT')")
    @Operation(summary = "Load live Parent Portal overview (school branding, linked children, balances, invoices, payments)")
    public ResponseEntity<ApiResponse<ParentPortalOverviewDto>> getParentOverview(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Parent portal data retrieved",
                parentPortalService.getOverview(principal)
        ));
    }

    @GetMapping("/me/students/{studentId}/photo")
    @PreAuthorize("hasRole('PARENT')")
    @Operation(summary = "Download authorized profile photo for a linked child")
    public ResponseEntity<Resource> getLinkedStudentPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId
    ) {
        ParentPortalService.PhotoResource photo = parentPortalService.loadLinkedStudentPhoto(principal, studentId);
        return ResponseEntity.ok()
                .contentType(photo.mediaType())
                .body(photo.resource());
    }

    @PostMapping("/me/payments")
    @PreAuthorize("hasRole('PARENT')")
    @Operation(summary = "Submit a full or partial UGX fee payment for a linked child (idempotent)")
    public ResponseEntity<ApiResponse<ParentPaymentResultDto>> submitParentPayment(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody SubmitParentPaymentRequest request
    ) {
        ParentPaymentResultDto result = parentPortalService.submitParentPayment(principal, request);
        HttpStatus status = result.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        String msg = result.idempotentReplay()
                ? "Duplicate submission prevented — existing payment receipt returned"
                : "Fee payment recorded successfully";
        return ResponseEntity.status(status).body(ApiResponse.ok(msg, result));
    }

    @GetMapping("/me/finance/payments/{paymentId}/receipt/pdf")
    @PreAuthorize("hasRole('PARENT')")
    @Operation(summary = "Download official PDF fee payment receipt for a linked child")
    public ResponseEntity<byte[]> downloadLinkedPaymentReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID paymentId
    ) {
        ParentPortalService.GeneratedReceipt doc = parentPortalService.generateLinkedPaymentReceiptPdf(principal, paymentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.filename() + "\"")
                .body(doc.content());
    }

    @GetMapping("/me/children/{studentId}/report-card/pdf")
    @PreAuthorize("hasRole('PARENT')")
    @Operation(summary = "Download official PDF student report card for an actively linked child")
    public ResponseEntity<byte[]> downloadLinkedChildReportCardPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId,
            @RequestParam(required = false) UUID enrollmentId,
            @RequestParam(required = false) UUID academicPeriodId
    ) {
        ParentPortalService.GeneratedReceipt doc =
                parentPortalService.generateLinkedChildReportCardPdf(principal, studentId, enrollmentId, academicPeriodId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.filename() + "\"")
                .body(doc.content());
    }
}
