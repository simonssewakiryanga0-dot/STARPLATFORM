package com.starplatform.modules.portal;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FeeReceiptPdfGenerator;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPaymentResultDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.SubmitParentPaymentRequest;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.portal.service.ParentPortalService;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParentFeePaymentTest {

    @Mock private ParentStudentLinkRepository linkRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository paymentRepository;
    @Mock private FinanceService financeService;
    @Mock private LocalFileStorageService fileStorageService;
    @Mock private AuditService auditService;

    private ParentPortalService service;
    private UUID schoolId;
    private UUID parentUserId;
    private UUID studentId;
    private UUID invoiceId;
    private StarPrincipal parentPrincipal;

    @BeforeEach
    void setUp() {
        service = new ParentPortalService(
                linkRepository,
                institutionRepository,
                studentRepository,
                enrollmentRepository,
                academicUnitRepository,
                academicYearRepository,
                invoiceRepository,
                paymentRepository,
                financeService,
                fileStorageService,
                auditService
        );
        schoolId = UUID.randomUUID();
        parentUserId = UUID.randomUUID();
        studentId = UUID.randomUUID();
        invoiceId = UUID.randomUUID();
        parentPrincipal = new StarPrincipal(
                parentUserId, "parent@kampalastar.ug", "Grace", "Namono",
                schoolId, false, List.of("PARENT"),
                List.of("parent.portal.read", "parent.payment.create"),
                UUID.randomUUID()
        );
    }

    private StudentInvoice sampleInvoice(String total, String paid, StudentInvoice.Status status) {
        StudentInvoice inv = new StudentInvoice();
        ReflectionTestUtils.setField(inv, "id", invoiceId);
        inv.setInstitutionId(schoolId);
        inv.setStudentId(studentId);
        inv.setInvoiceNumber("INV-2026-0042");
        inv.setFeeCategory("Tuition Term 1");
        inv.setTotalAmount(new BigDecimal(total));
        inv.setAmountPaid(new BigDecimal(paid));
        inv.setCurrencyCode("UGX");
        inv.setStatus(status);
        return inv;
    }

    @Test
    void recordsPartialAndFullPaymentsWithIdempotencyAndUpdatesInvoiceBalance() {
        StudentInvoice invoice = sampleInvoice("1000000.00", "0.00", StudentInvoice.Status.UNPAID);

        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(paymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "idem-partial-001"))
                .thenReturn(Optional.empty());
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId))
                .thenReturn(Optional.of(invoice));
        when(paymentRepository.countByInstitutionId(schoolId)).thenReturn(14L);
        when(paymentRepository.save(any(StudentPayment.class))).thenAnswer(inv -> {
            StudentPayment p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
            return p;
        });
        when(invoiceRepository.save(any(StudentInvoice.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Partial payment (400,000 of 1,000,000)
        ParentPaymentResultDto partial = service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, invoiceId, new BigDecimal("400000.00"),
                StudentPayment.PaymentMethod.MOBILE_MONEY, "MOMO-REF-7711",
                "idem-partial-001", "First installment"
        ));

        assertThat(partial.institutionId()).isEqualTo(schoolId);
        assertThat(partial.studentId()).isEqualTo(studentId);
        assertThat(partial.invoiceId()).isEqualTo(invoiceId);
        assertThat(partial.parentUserId()).isEqualTo(parentUserId);
        assertThat(partial.amountPaid()).isEqualByComparingTo("400000.00");
        assertThat(partial.invoiceBalanceRemaining()).isEqualByComparingTo("600000.00");
        assertThat(partial.invoiceStatus()).isEqualTo("PARTIAL");
        assertThat(partial.paymentStatus()).isEqualTo("COMPLETED");
        assertThat(partial.providerReference()).isEqualTo("MOMO-REF-7711");
        assertThat(partial.idempotentReplay()).isFalse();

        // 2. Remaining balance paid in full (600,000)
        when(paymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "idem-final-002"))
                .thenReturn(Optional.empty());
        when(paymentRepository.countByInstitutionId(schoolId)).thenReturn(15L);

        ParentPaymentResultDto finalPay = service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, invoiceId, new BigDecimal("600000.00"),
                StudentPayment.PaymentMethod.BANK_TRANSFER, "STANBIC-99201",
                "idem-final-002", "Final balance"
        ));

        assertThat(finalPay.invoiceBalanceRemaining()).isEqualByComparingTo("0.00");
        assertThat(finalPay.invoiceStatus()).isEqualTo("PAID");
        assertThat(finalPay.idempotentReplay()).isFalse();
    }

    @Test
    void replaysIdempotentPaymentWithoutDoubleChargingAndRejectsKeyReuseOnDifferentInvoice() {
        StudentInvoice invoice = sampleInvoice("1000000.00", "400000.00", StudentInvoice.Status.PARTIAL);
        StudentPayment existing = new StudentPayment();
        UUID existingPaymentId = UUID.randomUUID();
        ReflectionTestUtils.setField(existing, "id", existingPaymentId);
        existing.setInstitutionId(schoolId);
        existing.setStudentId(studentId);
        existing.setInvoiceId(invoiceId);
        existing.setParentUserId(parentUserId);
        existing.setReceiptNumber("FP-2026-00015");
        existing.setAmountPaid(new BigDecimal("400000.00"));
        existing.setCurrencyCode("UGX");
        existing.setPaymentMethod(StudentPayment.PaymentMethod.MOBILE_MONEY);
        existing.setProviderReference("MOMO-REF-7711");
        existing.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);
        existing.setIdempotencyKey("idem-retry-123");
        existing.setPaymentDate(LocalDate.now());

        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(paymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "idem-retry-123"))
                .thenReturn(Optional.of(existing));
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId))
                .thenReturn(Optional.of(invoice));

        ParentPaymentResultDto replay = service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, invoiceId, new BigDecimal("400000.00"),
                StudentPayment.PaymentMethod.MOBILE_MONEY, "MOMO-REF-7711",
                "idem-retry-123", null
        ));

        assertThat(replay.paymentId()).isEqualTo(existingPaymentId);
        assertThat(replay.receiptNumber()).isEqualTo("FP-2026-00015");
        assertThat(replay.idempotentReplay()).isTrue();
        verify(paymentRepository, never()).save(any());
        verify(invoiceRepository, never()).save(any());

        // Reusing the same idempotency key on a different invoice must fail with ConflictException
        UUID differentInvoiceId = UUID.randomUUID();
        assertThatThrownBy(() -> service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, differentInvoiceId, new BigDecimal("100000.00"),
                StudentPayment.PaymentMethod.ONLINE, null, "idem-retry-123", null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void rejectsOverpaymentAndPreservesInvoiceState() {
        StudentInvoice invoice = sampleInvoice("500000.00", "300000.00", StudentInvoice.Status.PARTIAL);

        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(paymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "idem-overpay-1"))
                .thenReturn(Optional.empty());
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId))
                .thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, invoiceId, new BigDecimal("250000.00"),
                StudentPayment.PaymentMethod.MOBILE_MONEY, null, "idem-overpay-1", null
        ))).isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("exceeds remaining invoice balance");

        assertThat(invoice.getAmountPaid()).isEqualByComparingTo("300000.00");
        assertThat(invoice.getStatus()).isEqualTo(StudentInvoice.Status.PARTIAL);
        verify(paymentRepository, never()).save(any());
        verify(invoiceRepository, never()).save(any());
    }

    @Test
    void blocksParentFromPayingUnlinkedChildOrMismatchedInvoice() {
        UUID otherChildId = UUID.randomUUID();
        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, otherChildId, ParentStudentLink.Status.ACTIVE)).thenReturn(false);

        assertThatThrownBy(() -> service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                otherChildId, invoiceId, new BigDecimal("50000.00"),
                StudentPayment.PaymentMethod.MOBILE_MONEY, null, "idem-unlinked-1", null
        ))).isInstanceOf(ForbiddenException.class);

        // Linked student, but invoice belongs to another student
        StudentInvoice otherStudentInvoice = sampleInvoice("500000.00", "0.00", StudentInvoice.Status.UNPAID);
        otherStudentInvoice.setStudentId(otherChildId);

        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(paymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "idem-mismatch-1"))
                .thenReturn(Optional.empty());
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId))
                .thenReturn(Optional.of(otherStudentInvoice));

        assertThatThrownBy(() -> service.submitParentPayment(parentPrincipal, new SubmitParentPaymentRequest(
                studentId, invoiceId, new BigDecimal("50000.00"),
                StudentPayment.PaymentMethod.MOBILE_MONEY, null, "idem-mismatch-1", null
        ))).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void generatesBrandedReceiptPdfWithSchoolLogoInvoiceRefAndBalance() throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.BLUE.getRGB());
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(img, "png", pngOut);

        FeeReceiptPdfGenerator generator = new FeeReceiptPdfGenerator();
        byte[] pdf = generator.generatePdf(new FeeReceiptPdfGenerator.ReceiptData(
                "Kampala Star Academy",
                "Kampala",
                "FP-2026-00015",
                "Joseph Kiggundu",
                "KSA-2026-0004",
                "Tuition Term 1",
                new BigDecimal("400000.00"),
                new BigDecimal("600000.00"),
                "UGX",
                "MOBILE_MONEY",
                LocalDate.of(2026, 3, 15),
                "INV-2026-0042",
                "MOMO-REF-7711",
                pngOut.toByteArray(),
                "#114488"
        ));

        assertThat(pdf).isNotNull();
        assertThat(pdf.length).isGreaterThan(500);
        String header = new String(pdf, 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }
}
