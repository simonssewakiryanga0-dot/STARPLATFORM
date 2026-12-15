package com.starplatform.modules.portal.dto;

import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentInvoiceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentItemDto;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Self-scoped Parent Portal DTOs.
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
            List<StudentPaymentItemDto> payments
    ) {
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
}
