package com.starplatform.modules.finance.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateExpenseRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateFeeStructureRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateInvoiceRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.FeeStructureDto;
import com.starplatform.modules.finance.dto.FinanceDtos.FinanceSummaryDto;
import com.starplatform.modules.finance.dto.FinanceDtos.RecordPaymentRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.SchoolExpenseDto;
import com.starplatform.modules.finance.dto.FinanceDtos.StudentInvoiceDto;
import com.starplatform.modules.finance.dto.FinanceDtos.StudentPaymentDto;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/finance")
@PreAuthorize("hasAuthority('finance.manage')")
@Tag(name = "School Finance", description = "Fee structures, student invoices, payments (UGX), expenses, and PDF receipts")
public class FinanceController {

    private final FinanceService financeService;

    public FinanceController(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Get school finance summary (Income, Expenses, Net Balance, Pending Fees)")
    public ResponseEntity<ApiResponse<FinanceSummaryDto>> summary(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Finance summary retrieved", financeService.getSummary(institutionId)));
    }

    @GetMapping("/fee-structures")
    @Operation(summary = "List fee structures")
    public ResponseEntity<ApiResponse<List<FeeStructureDto>>> listFeeStructures(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Fee structures retrieved", financeService.listFeeStructures(institutionId)));
    }

    @PostMapping("/fee-structures")
    @Operation(summary = "Create fee structure")
    public ResponseEntity<ApiResponse<FeeStructureDto>> createFeeStructure(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateFeeStructureRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Fee structure created", financeService.createFeeStructure(institutionId, request)));
    }

    @GetMapping("/invoices")
    @Operation(summary = "List student invoices")
    public ResponseEntity<ApiResponse<List<StudentInvoiceDto>>> listInvoices(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) UUID studentId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Invoices retrieved", financeService.listInvoices(institutionId, studentId)));
    }

    @PostMapping("/invoices")
    @Operation(summary = "Generate a student fee invoice")
    public ResponseEntity<ApiResponse<StudentInvoiceDto>> createInvoice(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateInvoiceRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Invoice created", financeService.createInvoice(institutionId, request, principal.userId())));
    }

    @GetMapping("/payments")
    @Operation(summary = "List recorded fee payments")
    public ResponseEntity<ApiResponse<List<StudentPaymentDto>>> listPayments(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Payments retrieved", financeService.listPayments(institutionId)));
    }

    @PostMapping("/payments")
    @Operation(summary = "Record a student fee payment (Cash, Mobile Money, Bank Transfer, or Online)")
    public ResponseEntity<ApiResponse<StudentPaymentDto>> recordPayment(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody RecordPaymentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Payment recorded successfully", financeService.recordPayment(institutionId, request, principal.userId())));
    }

    @GetMapping(value = "/payments/{id}/receipt/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Download official PDF Fee Payment Receipt")
    public ResponseEntity<byte[]> downloadReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        byte[] pdf = financeService.generatePaymentReceiptPdf(institutionId, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"fee-receipt-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/expenses")
    @Operation(summary = "Record a school expense")
    public ResponseEntity<ApiResponse<SchoolExpenseDto>> recordExpense(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateExpenseRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Expense recorded", financeService.recordExpense(institutionId, request, principal.userId())));
    }
}
