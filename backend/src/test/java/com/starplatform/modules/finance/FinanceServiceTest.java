package com.starplatform.modules.finance;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.dto.FinanceDtos.RecordPaymentRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.StudentPaymentDto;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.FeeStructureRepository;
import com.starplatform.modules.finance.repository.SchoolExpenseRepository;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FeeReceiptPdfGenerator;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceServiceTest {

    @Mock private FeeStructureRepository feeStructureRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository paymentRepository;
    @Mock private SchoolExpenseRepository expenseRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private AuditService auditService;

    private FeeReceiptPdfGenerator receiptPdfGenerator;
    private FinanceService financeService;

    @BeforeEach
    void setUp() {
        receiptPdfGenerator = new FeeReceiptPdfGenerator();
        financeService = new FinanceService(
                feeStructureRepository, invoiceRepository, paymentRepository, expenseRepository,
                studentRepository, institutionRepository, receiptPdfGenerator, auditService
        );
    }

    @Test
    void recordPaymentUpdatesInvoiceStatusToPaidAndGeneratesReceiptNumber() {
        UUID instId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        StudentInvoice invoice = new StudentInvoice();
        ReflectionTestUtils.setField(invoice, "id", invoiceId);
        invoice.setInstitutionId(instId);
        invoice.setStudentId(studentId);
        invoice.setFeeCategory("Tuition Fees");
        invoice.setTotalAmount(new BigDecimal("600000.00"));
        invoice.setAmountPaid(BigDecimal.ZERO);
        invoice.setStatus(StudentInvoice.Status.UNPAID);

        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, instId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.countByInstitutionId(instId)).thenReturn(0L);
        when(paymentRepository.save(any(StudentPayment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(invoiceRepository.save(any(StudentInvoice.class))).thenAnswer(inv -> inv.getArgument(0));

        StudentPaymentDto payment = financeService.recordPayment(
                instId,
                new RecordPaymentRequest(invoiceId, new BigDecimal("600000.00"),
                        StudentPayment.PaymentMethod.MOBILE_MONEY, LocalDate.now(), "Term 1 fees"),
                UUID.randomUUID()
        );

        assertThat(payment.receiptNumber()).startsWith("FP-").endsWith("-00001");
        assertThat(invoice.getStatus()).isEqualTo(StudentInvoice.Status.PAID);
        assertThat(invoice.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void recordPaymentRejectsOverpaymentExceedingBalance() {
        UUID instId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();

        StudentInvoice invoice = new StudentInvoice();
        invoice.setTotalAmount(new BigDecimal("600000.00"));
        invoice.setAmountPaid(new BigDecimal("500000.00"));
        invoice.setStatus(StudentInvoice.Status.PARTIAL);

        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, instId)).thenReturn(Optional.of(invoice));

        RecordPaymentRequest overpay = new RecordPaymentRequest(
                invoiceId, new BigDecimal("150000.00"), StudentPayment.PaymentMethod.CASH, LocalDate.now(), null
        );
        assertThatThrownBy(() -> financeService.recordPayment(instId, overpay, UUID.randomUUID()))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("exceeds remaining invoice balance");
    }

    @Test
    void receiptPdfGeneratorProducesValidPdf() {
        byte[] pdf = receiptPdfGenerator.generatePdf(new FeeReceiptPdfGenerator.ReceiptData(
                "T & T Junior School", "Kampala, Uganda", "FP-2026-00123",
                "Nankinga Grace", "STU-2026-001", "Tuition Fees",
                new BigDecimal("600000.00"), BigDecimal.ZERO, "UGX", "MOBILE_MONEY", LocalDate.now()
        ));
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }
}
