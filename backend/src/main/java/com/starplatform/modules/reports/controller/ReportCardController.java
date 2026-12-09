package com.starplatform.modules.reports.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.reports.entity.ReportTemplate;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Report card template catalog and live PDF report card download (STAR-API-001 Section 15).
 * Delegates all security resolution and repository access to ReportCardService (@Transactional)
 * so RlsTransactionAspect applies PostgreSQL RLS context before any SQL runs.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Report Cards", description = "Super Admin report templates and official PDF report card generation")
public class ReportCardController {

    private final ReportCardService reportCardService;

    public ReportCardController(ReportCardService reportCardService) {
        this.reportCardService = reportCardService;
    }

    @GetMapping("/report-templates")
    @Operation(summary = "List published Super Admin report-card templates")
    public ResponseEntity<ApiResponse<List<ReportTemplate>>> listTemplates() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Report card templates retrieved",
                reportCardService.listPublishedTemplates()
        ));
    }

    @GetMapping(value = "/reports/students/{studentId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('reportcard.generate')")
    @Operation(summary = "Generate and download official PDF Student Report Card")
    public ResponseEntity<byte[]> downloadStudentReportCardPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId,
            @RequestParam(required = false) UUID enrollmentId,
            @RequestParam(required = false) UUID academicPeriodId
    ) {
        byte[] pdf = reportCardService.generateStudentReportCardPdf(
                principal,
                studentId,
                enrollmentId,
                academicPeriodId
        );

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"report-card-" + studentId + ".pdf\""
                )
                .body(pdf);
    }
}
