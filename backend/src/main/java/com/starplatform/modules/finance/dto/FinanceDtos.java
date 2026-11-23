package com.starplatform.modules.finance.dto;

import com.starplatform.modules.finance.entity.FeeStructure;
import com.starplatform.modules.finance.entity.SchoolExpense;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class FinanceDtos {

    private FinanceDtos() {
    }

    public record CreateFeeStructureRequest(
            UUID academicPeriodId,
            UUID academicUnitId,
            @NotBlank @Size(max = 120) String feeCategory,
            @NotNull @DecimalMin("0.00") BigDecimal amount,
            String description
    ) {
    }

    public record FeeStructureDto(
            UUID id, UUID academicPeriodId, UUID academicUnitId, String feeCategory,
            BigDecimal amount, String currencyCode, String description
    ) {
        public static FeeStructureDto from(FeeStructure f) {
            return new FeeStructureDto(f.getId(), f.getAcademicPeriodId(), f.getAcademicUnitId(),
                    f.getFeeCategory(), f.getAmount(), f.getCurrencyCode(), f.getDescription());
        }
    }

    public record CreateInvoiceRequest(
            @NotNull UUID studentId,
            UUID academicPeriodId,
            @NotBlank @Size(max = 120) String feeCategory,
            @NotNull @DecimalMin("1.00") BigDecimal totalAmount,
            LocalDate dueDate
    ) {
    }

    public record StudentInvoiceDto(
            UUID id, UUID studentId, String invoiceNumber, String feeCategory,
            BigDecimal totalAmount, BigDecimal amountPaid, BigDecimal balance,
            String currencyCode, LocalDate dueDate, String status, Instant createdAt
    ) {
        public static StudentInvoiceDto from(StudentInvoice inv) {
            return new StudentInvoiceDto(
                    inv.getId(), inv.getStudentId(), inv.getInvoiceNumber(), inv.getFeeCategory(),
                    inv.getTotalAmount(), inv.getAmountPaid(), inv.getBalance(),
                    inv.getCurrencyCode(), inv.getDueDate(), inv.getStatus().name(), inv.getCreatedAt()
            );
        }
    }

    public record RecordPaymentRequest(
            @NotNull UUID invoiceId,
            @NotNull @DecimalMin("1.00") BigDecimal amountPaid,
            @NotNull StudentPayment.PaymentMethod paymentMethod,
            LocalDate paymentDate,
            String notes
    ) {
    }

    public record StudentPaymentDto(
            UUID id, UUID invoiceId, UUID studentId, String receiptNumber,
            BigDecimal amountPaid, String currencyCode, String paymentMethod,
            LocalDate paymentDate, String notes, Instant createdAt
    ) {
        public static StudentPaymentDto from(StudentPayment p) {
            return new StudentPaymentDto(
                    p.getId(), p.getInvoiceId(), p.getStudentId(), p.getReceiptNumber(),
                    p.getAmountPaid(), p.getCurrencyCode(), p.getPaymentMethod().name(),
                    p.getPaymentDate(), p.getNotes(), p.getCreatedAt()
            );
        }
    }

    public record CreateExpenseRequest(
            @NotBlank @Size(max = 120) String category,
            @NotBlank String description,
            @NotNull @DecimalMin("1.00") BigDecimal amount,
            LocalDate expenseDate
    ) {
    }

    public record SchoolExpenseDto(
            UUID id, String category, String description, BigDecimal amount,
            String currencyCode, LocalDate expenseDate, Instant createdAt
    ) {
        public static SchoolExpenseDto from(SchoolExpense e) {
            return new SchoolExpenseDto(e.getId(), e.getCategory(), e.getDescription(),
                    e.getAmount(), e.getCurrencyCode(), e.getExpenseDate(), e.getCreatedAt());
        }
    }

    public record FinanceSummaryDto(
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal netBalance,
            BigDecimal pendingFees,
            BigDecimal collectionRatePercent,
            String currencyCode
    ) {
    }
}
