package com.starplatform.modules.subscriptions;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentResultDto;
import com.starplatform.modules.portal.dto.PortalDtos.SubmitStudentPaymentRequest;
import com.starplatform.modules.portal.service.StudentPortalService;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutResultDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SuperAdminSubscriptionRevenueDto;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionHistory;
import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPaymentRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.modules.subscriptions.service.SubscriptionBillingService;
import com.starplatform.modules.subscriptions.service.SubscriptionReceiptPdfGenerator;
import com.starplatform.modules.subscriptions.service.SubscriptionService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionBillingAndStudentPaymentServiceTest {

    @Mock private InstitutionRepository institutionRepository;
    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionHistoryRepository historyRepository;
    @Mock private SubscriptionPaymentRepository subPaymentRepository;
    @Mock private SubscriptionService subscriptionService;
    @Mock private AuditService auditService;

    @Mock private StudentRepository studentRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository studentPaymentRepository;
    @Mock private FinanceService financeService;

    private SubscriptionBillingService billingService;
    private StudentPortalService studentPortalService;

    @BeforeEach
    void setUp() {
        billingService = new SubscriptionBillingService(
                institutionRepository,
                planRepository,
                subscriptionRepository,
                historyRepository,
                subPaymentRepository,
                subscriptionService,
                new SubscriptionReceiptPdfGenerator(),
                auditService
        );
        studentPortalService = new StudentPortalService(
                studentRepository, null, null, null, null, null, null, null, null,
                invoiceRepository, studentPaymentRepository, null, null, null,
                financeService, auditService
        );
    }

    @Test
    void schoolAdminSubscriptionCheckoutActivatesExtendsHandlesIdempotencyAndGeneratesPdf() throws Exception {
        UUID schoolId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        UUID subId = UUID.randomUUID();
        UUID payId = UUID.randomUUID();

        Institution school = new Institution();
        setId(school, schoolId);
        school.setInstitutionCode("KSA");
        school.setInstitutionName("Kampala Star Academy");

        SubscriptionPlan plan = new SubscriptionPlan();
        setId(plan, planId);
        plan.setPlanCode("PRO_TERMLY");
        plan.setPlanName("Pro Termly Plan");
        plan.setPriceAmount(new BigDecimal("450000"));
        plan.setCurrencyCode("UGX");
        plan.setBillingInterval(SubscriptionPlan.BillingInterval.TERMLY);
        plan.setActive(true);

        Instant futureExpiry = Instant.now().plus(10, ChronoUnit.DAYS);
        Subscription existingSub = new Subscription();
        setId(existingSub, subId);
        existingSub.setInstitution(school);
        existingSub.setPlan(plan);
        existingSub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
        existingSub.setStartsAt(Instant.now().minus(110, ChronoUnit.DAYS));
        existingSub.setEndsAt(futureExpiry);

        StarPrincipal admin = new StarPrincipal(
                adminId, "admin@ksa.ac.ug", "Alice", "Admin", schoolId, false,
                List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID()
        );

        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        when(planRepository.findByPlanCodeIgnoreCase("PRO_TERMLY")).thenReturn(Optional.of(plan));
        when(subPaymentRepository.findByIdempotencyKey("sub-key-001")).thenReturn(Optional.empty());
        when(subscriptionRepository.findLatestByInstitutionId(schoolId)).thenReturn(Optional.of(existingSub));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepository.save(any(SubscriptionHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subPaymentRepository.count()).thenReturn(4L);
        when(subPaymentRepository.save(any(SubscriptionPayment.class))).thenAnswer(inv -> {
            SubscriptionPayment p = inv.getArgument(0);
            setId(p, payId);
            return p;
        });

        SubscriptionCheckoutRequest req = new SubscriptionCheckoutRequest(
                "PRO_TERMLY", 1, SubscriptionPayment.PaymentMethod.MTN_MOMO,
                "+256772111222", "MOMO-REF-99", "sub-key-001", "Term 2 renewal"
        );

        SubscriptionCheckoutResultDto result = billingService.checkoutSubscription(admin, req);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(result.payment().amountUgx()).isEqualByComparingTo("450000");
        assertThat(result.payment().receiptNumber()).startsWith("SP-SUB-");
        assertThat(result.subscription().endsAt()).isAfter(futureExpiry.plus(119, ChronoUnit.DAYS));

        // Duplicate idempotency key replays cleanly
        SubscriptionPayment savedPayment = new SubscriptionPayment();
        setId(savedPayment, payId);
        savedPayment.setInstitutionId(schoolId);
        savedPayment.setSubscriptionId(subId);
        savedPayment.setSubscriptionPlanId(planId);
        savedPayment.setAmountUgx(new BigDecimal("450000"));
        savedPayment.setCurrencyCode("UGX");
        savedPayment.setPaymentMethod(SubscriptionPayment.PaymentMethod.MTN_MOMO);
        savedPayment.setPaymentStatus(SubscriptionPayment.PaymentStatus.COMPLETED);
        savedPayment.setReceiptNumber(result.payment().receiptNumber());
        savedPayment.setIdempotencyKey("sub-key-001");

        when(subPaymentRepository.findByIdempotencyKey("sub-key-001")).thenReturn(Optional.of(savedPayment));
        when(subscriptionRepository.findById(subId)).thenReturn(Optional.of(existingSub));

        SubscriptionCheckoutResultDto replay = billingService.checkoutSubscription(admin, req);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.payment().receiptNumber()).isEqualTo(result.payment().receiptNumber());

        // Official Subscription Receipt PDF generation & cross-school isolation
        when(subPaymentRepository.findByIdAndInstitutionId(payId, schoolId)).thenReturn(Optional.of(savedPayment));
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan));
        var pdfDoc = billingService.generateReceiptPdf(admin, payId);
        assertThat(pdfDoc.content().length).isGreaterThan(500);
        assertThat(new String(pdfDoc.content(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        UUID otherSchoolId = UUID.randomUUID();
        StarPrincipal otherSchoolAdmin = new StarPrincipal(
                UUID.randomUUID(), "other@schoolb.ug", "Bob", "Admin", otherSchoolId, false,
                List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID()
        );
        when(subPaymentRepository.findByIdAndInstitutionId(payId, otherSchoolId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> billingService.generateReceiptPdf(otherSchoolAdmin, payId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void superAdminSubscriptionRevenueAggregatesSchoolSubscriptionsAndBlocksNonSuperAdmin() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();

        Institution schoolA = new Institution();
        setId(schoolA, schoolAId);
        schoolA.setInstitutionCode("TTJS");
        schoolA.setInstitutionName("T & T Junior School");

        SubscriptionPlan plan = new SubscriptionPlan();
        setId(plan, planId);
        plan.setPlanCode("PRO_YEARLY");
        plan.setPlanName("Pro Yearly");
        plan.setBillingInterval(SubscriptionPlan.BillingInterval.YEARLY);

        SubscriptionPayment sp = new SubscriptionPayment();
        setId(sp, UUID.randomUUID());
        sp.setInstitutionId(schoolAId);
        sp.setSubscriptionPlanId(planId);
        sp.setAmountUgx(new BigDecimal("1200000"));
        sp.setCurrencyCode("UGX");
        sp.setPaymentMethod(SubscriptionPayment.PaymentMethod.AIRTEL_MONEY);
        sp.setPaymentStatus(SubscriptionPayment.PaymentStatus.COMPLETED);
        sp.setReceiptNumber("SP-SUB-2026-00001-ABCD");

        StarPrincipal superAdmin = new StarPrincipal(
                UUID.randomUUID(), "superadmin@starplatform.ug", "Simon", "Ssewakiryanga", null, true,
                List.of("SUPER_ADMIN"), List.of(), UUID.randomUUID()
        );
        StarPrincipal schoolAdmin = new StarPrincipal(
                UUID.randomUUID(), "admin@ttjs.ac.ug", "Admin", "TT", schoolAId, false,
                List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID()
        );

        when(subPaymentRepository.findAllByOrderByPaidAtDescCreatedAtDesc()).thenReturn(List.of(sp));
        when(institutionRepository.findAll()).thenReturn(List.of(schoolA));
        when(planRepository.findAll()).thenReturn(List.of(plan));

        SuperAdminSubscriptionRevenueDto revenue = billingService.getSuperAdminSubscriptionRevenue(superAdmin);
        assertThat(revenue.totalRevenueUgx()).isEqualByComparingTo("1200000");
        assertThat(revenue.totalPaymentsCount()).isEqualTo(1);
        assertThat(revenue.payingSchoolsCount()).isEqualTo(1);
        assertThat(revenue.payments().get(0).institutionName()).isEqualTo("T & T Junior School");

        assertThatThrownBy(() -> billingService.getSuperAdminSubscriptionRevenue(schoolAdmin))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void studentSelfPaymentUpdatesBalanceSetsStudentPayerRoleHandlesIdempotencyAndBlocksOtherStudentInvoice() throws Exception {
        UUID schoolId = UUID.randomUUID();
        UUID studentUserId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID otherStudentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID otherInvoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        Student student = new Student();
        setId(student, studentId);
        student.setInstitutionId(schoolId);
        student.setUserId(studentUserId);
        student.setAdmissionNumber("KSA-2026-0001");
        student.setFirstName("Grace");
        student.setLastName("Nankinga");

        StudentInvoice ownInvoice = new StudentInvoice();
        setId(ownInvoice, invoiceId);
        ownInvoice.setInstitutionId(schoolId);
        ownInvoice.setStudentId(studentId);
        ownInvoice.setInvoiceNumber("INV-2026-0001");
        ownInvoice.setFeeCategory("Tuition Fees");
        ownInvoice.setTotalAmount(new BigDecimal("600000"));
        ownInvoice.setAmountPaid(BigDecimal.ZERO);
        ownInvoice.setCurrencyCode("UGX");
        ownInvoice.setStatus(StudentInvoice.Status.UNPAID);

        StudentInvoice otherInvoice = new StudentInvoice();
        setId(otherInvoice, otherInvoiceId);
        otherInvoice.setInstitutionId(schoolId);
        otherInvoice.setStudentId(otherStudentId);
        otherInvoice.setInvoiceNumber("INV-2026-0099");
        otherInvoice.setTotalAmount(new BigDecimal("500000"));
        otherInvoice.setAmountPaid(BigDecimal.ZERO);
        otherInvoice.setStatus(StudentInvoice.Status.UNPAID);

        StarPrincipal studentPrincipal = new StarPrincipal(
                studentUserId, "grace@ksa.ac.ug", "Grace", "Nankinga", schoolId, false,
                List.of("STUDENT"), List.of(), UUID.randomUUID()
        );

        when(studentRepository.findByUserIdAndInstitutionId(studentUserId, schoolId)).thenReturn(Optional.of(student));
        when(studentPaymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "stu-key-1")).thenReturn(Optional.empty());
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId)).thenReturn(Optional.of(ownInvoice));
        when(studentPaymentRepository.countByInstitutionId(schoolId)).thenReturn(0L);
        when(studentPaymentRepository.save(any(StudentPayment.class))).thenAnswer(inv -> {
            StudentPayment p = inv.getArgument(0);
            setId(p, paymentId);
            return p;
        });
        when(invoiceRepository.save(any(StudentInvoice.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Partial self-payment succeeds with payerRole = STUDENT
        SubmitStudentPaymentRequest req = new SubmitStudentPaymentRequest(
                invoiceId, new BigDecimal("250000"), StudentPayment.PaymentMethod.MOBILE_MONEY,
                "+256772555666", null, "stu-key-1", "Partial tuition"
        );
        StudentPaymentResultDto res = studentPortalService.submitOwnPayment(studentPrincipal, req);
        assertThat(res.idempotentReplay()).isFalse();
        assertThat(res.payerRole()).isEqualTo("STUDENT");
        assertThat(res.payerPhone()).isEqualTo("+256772555666");
        assertThat(res.invoiceBalanceRemaining()).isEqualByComparingTo("350000");
        assertThat(res.invoiceStatus()).isEqualTo("PARTIAL");

        // 2. Duplicate idempotency key replays cleanly; mismatched invoice throws ConflictException
        StudentPayment existingPay = new StudentPayment();
        setId(existingPay, paymentId);
        existingPay.setInstitutionId(schoolId);
        existingPay.setInvoiceId(invoiceId);
        existingPay.setStudentId(studentId);
        existingPay.setPayerRole(StudentPayment.PayerRole.STUDENT);
        existingPay.setAmountPaid(new BigDecimal("250000"));
        existingPay.setCurrencyCode("UGX");
        existingPay.setPaymentMethod(StudentPayment.PaymentMethod.MOBILE_MONEY);
        existingPay.setReceiptNumber(res.receiptNumber());
        existingPay.setIdempotencyKey("stu-key-1");

        when(studentPaymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "stu-key-1"))
                .thenReturn(Optional.of(existingPay));
        StudentPaymentResultDto replay = studentPortalService.submitOwnPayment(studentPrincipal, req);
        assertThat(replay.idempotentReplay()).isTrue();

        SubmitStudentPaymentRequest conflictReq = new SubmitStudentPaymentRequest(
                otherInvoiceId, new BigDecimal("100000"), StudentPayment.PaymentMethod.MOBILE_MONEY,
                null, null, "stu-key-1", null
        );
        assertThatThrownBy(() -> studentPortalService.submitOwnPayment(studentPrincipal, conflictReq))
                .isInstanceOf(ConflictException.class);

        // 3. Paying another student's invoice is strictly Forbidden
        when(studentPaymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "stu-key-other"))
                .thenReturn(Optional.empty());
        when(invoiceRepository.findByIdAndInstitutionId(otherInvoiceId, schoolId))
                .thenReturn(Optional.of(otherInvoice));
        SubmitStudentPaymentRequest otherReq = new SubmitStudentPaymentRequest(
                otherInvoiceId, new BigDecimal("100000"), StudentPayment.PaymentMethod.MOBILE_MONEY,
                null, null, "stu-key-other", null
        );
        assertThatThrownBy(() -> studentPortalService.submitOwnPayment(studentPrincipal, otherReq))
                .isInstanceOf(ForbiddenException.class);

        // 4. Overpayment exceeds balance -> BusinessValidationException
        when(studentPaymentRepository.findByInstitutionIdAndIdempotencyKey(schoolId, "stu-key-over"))
                .thenReturn(Optional.empty());
        SubmitStudentPaymentRequest overReq = new SubmitStudentPaymentRequest(
                invoiceId, new BigDecimal("999999"), StudentPayment.PaymentMethod.MOBILE_MONEY,
                null, null, "stu-key-over", null
        );
        assertThatThrownBy(() -> studentPortalService.submitOwnPayment(studentPrincipal, overReq))
                .isInstanceOf(BusinessValidationException.class);
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Class<?> cls = entity.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entity, id);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException("id not found on " + entity.getClass().getName());
    }
}
