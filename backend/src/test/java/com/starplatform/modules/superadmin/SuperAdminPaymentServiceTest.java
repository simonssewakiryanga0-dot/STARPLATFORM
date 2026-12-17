package com.starplatform.modules.superadmin;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.PlatformPaymentsSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentsResponseDto;
import com.starplatform.modules.superadmin.service.SuperAdminPaymentService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SuperAdminPaymentServiceTest {

    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository paymentRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private FinanceService financeService;

    private SuperAdminPaymentService service;
    private StarPrincipal superAdmin;
    private StarPrincipal schoolAdmin;
    private UUID schoolAId;
    private UUID schoolBId;

    @BeforeEach
    void setUp() {
        service = new SuperAdminPaymentService(
                institutionRepository,
                invoiceRepository,
                paymentRepository,
                studentRepository,
                financeService
        );
        schoolAId = UUID.randomUUID();
        schoolBId = UUID.randomUUID();
        superAdmin = new StarPrincipal(
                UUID.randomUUID(), "owner@starplatform.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"), List.of("platform.dashboard.view"), UUID.randomUUID()
        );
        schoolAdmin = new StarPrincipal(
                UUID.randomUUID(), "admin@schoola.ug", "Sarah", "Kato",
                schoolAId, false, List.of("SCHOOL_ADMIN"), List.of("finance.manage"), UUID.randomUUID()
        );
    }

    private Institution buildSchool(UUID id, String code, String name) {
        Institution inst = new Institution();
        ReflectionTestUtils.setField(inst, "id", id);
        inst.setInstitutionCode(code);
        inst.setInstitutionName(name);
        inst.setStatus(Institution.InstitutionStatus.ACTIVE);
        return inst;
    }

    @Test
    void aggregatesPaymentsAcrossSchoolsForSuperAdminAndBlocksNonSuperAdmin() {
        Institution schoolA = buildSchool(schoolAId, "KSA", "Kampala Star Academy");
        Institution schoolB = buildSchool(schoolBId, "VPS", "Victoria Primary School");

        StudentInvoice invA = new StudentInvoice();
        ReflectionTestUtils.setField(invA, "id", UUID.randomUUID());
        invA.setInstitutionId(schoolAId);
        invA.setTotalAmount(new BigDecimal("1000000"));
        invA.setAmountPaid(new BigDecimal("600000"));
        invA.setStatus(StudentInvoice.Status.PARTIAL);

        StudentInvoice invB = new StudentInvoice();
        ReflectionTestUtils.setField(invB, "id", UUID.randomUUID());
        invB.setInstitutionId(schoolBId);
        invB.setTotalAmount(new BigDecimal("500000"));
        invB.setAmountPaid(new BigDecimal("500000"));
        invB.setStatus(StudentInvoice.Status.PAID);

        StudentPayment payA = new StudentPayment();
        ReflectionTestUtils.setField(payA, "id", UUID.randomUUID());
        payA.setInstitutionId(schoolAId);
        payA.setAmountPaid(new BigDecimal("600000"));
        payA.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);

        StudentPayment payB = new StudentPayment();
        ReflectionTestUtils.setField(payB, "id", UUID.randomUUID());
        payB.setInstitutionId(schoolBId);
        payB.setAmountPaid(new BigDecimal("500000"));
        payB.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);

        when(institutionRepository.findAll()).thenReturn(List.of(schoolA, schoolB));
        when(invoiceRepository.findAll()).thenReturn(List.of(invA, invB));
        when(paymentRepository.findAll()).thenReturn(List.of(payA, payB));

        PlatformPaymentsSummaryDto summary = service.getPlatformPaymentSummary(superAdmin);

        assertThat(summary.totalSchools()).isEqualTo(2);
        assertThat(summary.totalPaymentsCount()).isEqualTo(2);
        assertThat(summary.totalBilled()).isEqualByComparingTo("1500000");
        assertThat(summary.totalCollected()).isEqualByComparingTo("1100000");
        assertThat(summary.totalPending()).isEqualByComparingTo("400000");
        assertThat(summary.schools()).hasSize(2);

        // Non-Super Admin is rejected server-side
        assertThatThrownBy(() -> service.getPlatformPaymentSummary(schoolAdmin))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void requiresExplicitSchoolSelectionAndIsolatesReceiptsBySelectedSchool() {
        assertThatThrownBy(() -> service.listSchoolPayments(superAdmin, null))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("explicitly select a school");

        assertThatThrownBy(() -> service.downloadSchoolPaymentReceiptPdf(superAdmin, null, UUID.randomUUID()))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("explicitly select a school");

        Institution schoolA = buildSchool(schoolAId, "KSA", "Kampala Star Academy");
        UUID studentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        UUID schoolBPaymentId = UUID.randomUUID();

        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", studentId);
        student.setInstitutionId(schoolAId);
        student.setFirstName("David");
        student.setLastName("Okello");
        student.setAdmissionNumber("KSA-2026-011");

        StudentInvoice inv = new StudentInvoice();
        ReflectionTestUtils.setField(inv, "id", invoiceId);
        inv.setInstitutionId(schoolAId);
        inv.setStudentId(studentId);
        inv.setInvoiceNumber("INV-2026-00011");
        inv.setFeeCategory("Tuition Term 1");
        inv.setTotalAmount(new BigDecimal("800000"));
        inv.setAmountPaid(new BigDecimal("400000"));
        inv.setStatus(StudentInvoice.Status.PARTIAL);

        StudentPayment pay = new StudentPayment();
        ReflectionTestUtils.setField(pay, "id", paymentId);
        pay.setInstitutionId(schoolAId);
        pay.setStudentId(studentId);
        pay.setInvoiceId(invoiceId);
        pay.setReceiptNumber("FP-2026-00011");
        pay.setAmountPaid(new BigDecimal("400000"));
        pay.setCurrencyCode("UGX");
        pay.setPaymentMethod(StudentPayment.PaymentMethod.MOBILE_MONEY);
        pay.setProviderReference("MOMO-1122");
        pay.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);
        pay.setPaymentDate(LocalDate.of(2026, 3, 15));

        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));
        when(invoiceRepository.findAllByInstitutionIdOrderByCreatedAtDesc(schoolAId)).thenReturn(List.of(inv));
        when(paymentRepository.findAllByInstitutionIdOrderByPaymentDateDescCreatedAtDesc(schoolAId)).thenReturn(List.of(pay));
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolAId)).thenReturn(Optional.of(student));

        ScopedSchoolPaymentsResponseDto scoped = service.listSchoolPayments(superAdmin, schoolAId);
        assertThat(scoped.institutionId()).isEqualTo(schoolAId);
        assertThat(scoped.payments()).hasSize(1);
        assertThat(scoped.payments().get(0).receiptNumber()).isEqualTo("FP-2026-00011");
        assertThat(scoped.payments().get(0).studentName()).isEqualTo("David Okello");

        // School B's payment ID cannot be downloaded under School A's selected school scope
        when(paymentRepository.findByIdAndInstitutionId(schoolBPaymentId, schoolAId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.downloadSchoolPaymentReceiptPdf(superAdmin, schoolAId, schoolBPaymentId))
                .isInstanceOf(ResourceNotFoundException.class);

        // School A's payment ID downloads School A's branded PDF receipt
        when(paymentRepository.findByIdAndInstitutionId(paymentId, schoolAId)).thenReturn(Optional.of(pay));
        when(financeService.generatePaymentReceiptPdf(schoolAId, paymentId)).thenReturn("%PDF-1.4".getBytes());

        SuperAdminPaymentService.GeneratedSchoolReceipt receipt =
                service.downloadSchoolPaymentReceiptPdf(superAdmin, schoolAId, paymentId);
        assertThat(receipt.filename()).isEqualTo("fee-receipt-FP-2026-00011.pdf");
        assertThat(receipt.content().length).isGreaterThan(0);
    }
}
