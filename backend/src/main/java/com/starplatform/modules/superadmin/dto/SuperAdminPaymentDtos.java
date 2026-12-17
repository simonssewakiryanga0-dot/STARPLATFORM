package com.starplatform.modules.superadmin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Phase 6: Multi-School Payment Routing DTOs for Super Admin oversight.
 * Aggregated metrics span schools, while individual payment actions strictly require
 * explicit school selection (institutionId).
 */
public final class SuperAdminPaymentDtos {

    private SuperAdminPaymentDtos() {
    }

    public record SchoolPaymentAggregateDto(
            UUID institutionId,
            String institutionCode,
            String institutionName,
            String status,
            BigDecimal totalBilled,
            BigDecimal totalCollected,
            BigDecimal totalPending,
            long paymentCount,
            String currencyCode
    ) {
    }

    public record PlatformPaymentsSummaryDto(
            long totalSchools,
            long totalPaymentsCount,
            BigDecimal totalBilled,
            BigDecimal totalCollected,
            BigDecimal totalPending,
            String currencyCode,
            List<SchoolPaymentAggregateDto> schools
    ) {
    }

    public record ScopedSchoolPaymentDto(
            UUID paymentId,
            UUID institutionId,
            String institutionName,
            UUID studentId,
            String studentName,
            String admissionNumber,
            UUID invoiceId,
            String invoiceNumber,
            String feeCategory,
            String receiptNumber,
            BigDecimal amountPaid,
            String currencyCode,
            String paymentMethod,
            String providerReference,
            String paymentStatus,
            UUID parentUserId,
            LocalDate paymentDate,
            Instant createdAt
    ) {
    }

    public record ScopedSchoolPaymentsResponseDto(
            UUID institutionId,
            String institutionCode,
            String institutionName,
            BigDecimal totalBilled,
            BigDecimal totalCollected,
            BigDecimal totalPending,
            String currencyCode,
            List<ScopedSchoolPaymentDto> payments
    ) {
    }
}
