package com.starplatform.modules.portal.dto;

import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.portal.dto.PortalDtos.StudentAttendanceOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentEnrollmentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentInvoiceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentLibraryOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentResultItemDto;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Self-scoped Parent Portal DTOs (Phase 4 & Phase 5).
 * Every field is scoped strictly to the authenticated parent's linked children inside their school.
 */
public final class ParentPortalDtos {

    private ParentPortalDtos() {
    }

    public record ParentLinkedStudentDto(
            StudentDto student,
            String relationship,
            boolean primaryGuardian,
            String activeClassName,
            String academicYearName,
            String rollNumber,
            BigDecimal totalBilled,
            BigDecimal totalPaid,
            BigDecimal totalBalance,
            String currencyCode,
            List<StudentInvoiceItemDto> invoices,
            List<StudentPaymentItemDto> payments,
            List<StudentEnrollmentItemDto> enrollments,
            List<AcademicPeriodDto> academicPeriods,
            List<StudentResultItemDto> results,
            StudentAttendanceOverviewDto attendance,
            StudentLibraryOverviewDto library
    ) {
        public ParentLinkedStudentDto(
                StudentDto student,
                String relationship,
                boolean primaryGuardian,
                String activeClassName,
                String academicYearName,
                String rollNumber,
                BigDecimal totalBilled,
                BigDecimal totalPaid,
                BigDecimal totalBalance,
                String currencyCode,
                List<StudentInvoiceItemDto> invoices,
                List<StudentPaymentItemDto> payments
        ) {
            this(student, relationship, primaryGuardian, activeClassName, academicYearName, rollNumber,
                    totalBilled, totalPaid, totalBalance, currencyCode, invoices, payments,
                    List.of(), List.of(), List.of(), null, null);
        }
    }

    public record ParentPortalOverviewDto(
            InstitutionSummaryDto school,
            String parentName,
            String parentEmail,
            BigDecimal totalBilled,
            BigDecimal totalPaid,
            BigDecimal totalBalance,
            String currencyCode,
            List<ParentLinkedStudentDto> children
    ) {
    }

    public record SubmitParentPaymentRequest(
            @NotNull(message = "Student is required") UUID studentId,
            @NotNull(message = "Invoice is required") UUID invoiceId,
            @NotNull(message = "Payment amount is required") @DecimalMin(value = "1.00", message = "Payment amount must be at least 1 UGX") BigDecimal amount,
            @NotNull(message = "Payment method is required") StudentPayment.PaymentMethod paymentMethod,
            @Size(max = 120) String providerReference,
            @NotBlank(message = "Idempotency key is required") @Size(max = 128) String idempotencyKey,
            @Size(max = 500) String notes
    ) {
    }

    public record ParentPaymentResultDto(
            UUID paymentId,
            UUID institutionId,
            UUID studentId,
            UUID invoiceId,
            UUID parentUserId,
            String invoiceNumber,
            String receiptNumber,
            BigDecimal amountPaid,
            BigDecimal invoiceBalanceRemaining,
            String invoiceStatus,
            String currencyCode,
            String paymentMethod,
            String providerReference,
            String paymentStatus,
            LocalDate paymentDate,
            Instant createdAt,
            boolean idempotentReplay
    ) {
    }
}
