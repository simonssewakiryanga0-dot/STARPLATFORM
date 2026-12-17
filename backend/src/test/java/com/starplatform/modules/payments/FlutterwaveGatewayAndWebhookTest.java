package com.starplatform.modules.payments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.payments.config.PaymentGatewayProperties;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.GatewayPaymentIntentDto;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.InitiateGatewayPaymentRequest;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.SchoolPayoutConfigDto;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.SchoolPayoutConfigRequest;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.WebhookAckDto;
import com.starplatform.modules.payments.entity.GatewayPaymentIntent;
import com.starplatform.modules.payments.entity.PaymentWebhookEvent;
import com.starplatform.modules.payments.gateway.FlutterwavePaymentProvider;
import com.starplatform.modules.payments.gateway.PaymentGatewayProvider;
import com.starplatform.modules.payments.gateway.SandboxPaymentProvider;
import com.starplatform.modules.payments.repository.GatewayPaymentIntentRepository;
import com.starplatform.modules.payments.repository.PaymentWebhookEventRepository;
import com.starplatform.modules.payments.service.PaymentGatewayOrchestrationService;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPaymentRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.security.RlsSessionManager;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Option C Fintech Verification Suite:
 * Validates Flutterwave v3 Uganda payload construction, multi-school split subaccounts,
 * constant-time `verif-hash` signature verification, mandatory server-to-server re-verification
 * against amount/currency tampering, atomic & idempotent webhook settlement, sandbox isolation,
 * and Super Admin payout subaccount security.
 */
@ExtendWith(MockitoExtension.class)
class FlutterwaveGatewayAndWebhookTest {

    @Mock private FlutterwavePaymentProvider flutterwaveProvider;
    @Mock private GatewayPaymentIntentRepository intentRepository;
    @Mock private PaymentWebhookEventRepository webhookEventRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private ParentStudentLinkRepository parentLinkRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository studentPaymentRepository;
    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionHistoryRepository subscriptionHistoryRepository;
    @Mock private SubscriptionPaymentRepository subscriptionPaymentRepository;
    @Mock private AuditService auditService;
    @Mock private RlsSessionManager rlsSessionManager;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private PaymentGatewayProperties properties;
    private SandboxPaymentProvider sandboxProvider;
    private PaymentGatewayOrchestrationService service;

    private final UUID schoolId = UUID.randomUUID();
    private final UUID parentUserId = UUID.randomUUID();
    private final UUID schoolAdminUserId = UUID.randomUUID();
    private final UUID superAdminUserId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID invoiceId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        properties = new PaymentGatewayProperties();
        properties.setProvider("sandbox");
        properties.getFlutterwave().setSecretKey("FLWSECK_TEST-secret-key-12345");
        properties.getFlutterwave().setWebhookSecretHash("star-flw-webhook-hash-2026");
        properties.getFlutterwave().setRedirectUrl("https://starplatform.ug/payment-return");

        sandboxProvider = new SandboxPaymentProvider(properties);
        lenient().when(flutterwaveProvider.providerType()).thenReturn(GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE);
        lenient().when(intentRepository.save(any(GatewayPaymentIntent.class))).thenAnswer(inv -> {
            GatewayPaymentIntent intent = inv.getArgument(0);
            if (intent.getId() == null) setEntityId(intent, UUID.randomUUID());
            return intent;
        });
        lenient().when(studentPaymentRepository.save(any(StudentPayment.class))).thenAnswer(inv -> {
            StudentPayment p = inv.getArgument(0);
            if (p.getId() == null) setEntityId(p, UUID.randomUUID());
            return p;
        });
        lenient().when(subscriptionPaymentRepository.save(any(SubscriptionPayment.class))).thenAnswer(inv -> {
            SubscriptionPayment p = inv.getArgument(0);
            if (p.getId() == null) setEntityId(p, UUID.randomUUID());
            return p;
        });
        lenient().when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> {
            Subscription s = inv.getArgument(0);
            if (s.getId() == null) setEntityId(s, UUID.randomUUID());
            return s;
        });
        lenient().when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        service = new PaymentGatewayOrchestrationService(
                properties,
                flutterwaveProvider,
                sandboxProvider,
                intentRepository,
                webhookEventRepository,
                institutionRepository,
                studentRepository,
                parentLinkRepository,
                invoiceRepository,
                studentPaymentRepository,
                planRepository,
                subscriptionRepository,
                subscriptionHistoryRepository,
                subscriptionPaymentRepository,
                auditService,
                rlsSessionManager,
                objectMapper
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void flutterwavePayloadAttachesSubaccountForSchoolFeesAndOmitsForPlatformSubscriptions() {
        FlutterwavePaymentProvider realProvider = new FlutterwavePaymentProvider(properties, objectMapper);

        // 1. School fee payment -> MUST split to school's verified subaccount with platform commission
        PaymentGatewayProvider.InitiationCommand feeCmd = new PaymentGatewayProvider.InitiationCommand(
                "STAR-FEE-2026-001",
                new BigDecimal("350000"),
                "UGX",
                "MTN_MOMO",
                "Simon Parent",
                "parent@ttjs.ac.ug",
                "+256772123456",
                "T & T Junior School — School Fees",
                "Tuition Term 1",
                "RS_SCHOOL_SUBACCOUNT_999",
                new BigDecimal("2.50"),
                Map.of("payment_scope", "STUDENT_FEE")
        );
        Map<String, Object> feePayload = realProvider.buildStandardCheckoutPayload(feeCmd, "https://starplatform.ug/return");
        assertEquals("UGX", feePayload.get("currency"));
        assertEquals("mobilemoneyuganda", feePayload.get("payment_options"));
        List<Map<String, Object>> subaccounts = (List<Map<String, Object>>) feePayload.get("subaccounts");
        assertNotNull(subaccounts);
        assertEquals(1, subaccounts.size());
        assertEquals("RS_SCHOOL_SUBACCOUNT_999", subaccounts.get(0).get("id"));
        assertEquals("percentage", subaccounts.get(0).get("transaction_charge_type"));
        assertEquals(new BigDecimal("2.50"), subaccounts.get(0).get("transaction_charge"));

        // 2. School subscription payment -> MUST omit subaccounts so 100% settles to STAR PLATFORM
        PaymentGatewayProvider.InitiationCommand subCmd = new PaymentGatewayProvider.InitiationCommand(
                "STAR-SUB-2026-001",
                new BigDecimal("450000"),
                "UGX",
                "CARD",
                "School Admin",
                "admin@ttjs.ac.ug",
                "+256700111222",
                "STAR PLATFORM Subscription",
                "Pro Termly Plan",
                null,
                BigDecimal.ZERO,
                Map.of("payment_scope", "SUBSCRIPTION")
        );
        Map<String, Object> subPayload = realProvider.buildStandardCheckoutPayload(subCmd, "https://starplatform.ug/return");
        assertEquals("card,mobilemoneyuganda", subPayload.get("payment_options"));
        assertNull(subPayload.get("subaccounts"), "Subscription payment must settle 100% to STAR PLATFORM with no subaccount");
    }

    @Test
    void flutterwaveConstantTimeSignatureVerificationRejectsTamperedOrMissingHash() {
        FlutterwavePaymentProvider realProvider = new FlutterwavePaymentProvider(properties, objectMapper);
        assertTrue(realProvider.verifyWebhookSignature("star-flw-webhook-hash-2026"));
        assertFalse(realProvider.verifyWebhookSignature("wrong-hash"));
        assertFalse(realProvider.verifyWebhookSignature(""));
        assertFalse(realProvider.verifyWebhookSignature(null));
    }

    @Test
    void webhookRejectsInvalidVerifHashWith401WithoutTouchingDatabase() {
        properties.setProvider("flutterwave");
        when(flutterwaveProvider.verifyWebhookSignature("bad-signature")).thenReturn(false);

        assertThrows(UnauthorizedException.class, () ->
                service.handleFlutterwaveWebhook("bad-signature", "{\"event\":\"charge.completed\"}"));

        verify(rlsSessionManager, never()).applyContext(any(), any(), any(Boolean.class));
        verify(intentRepository, never()).findByTxRef(any());
    }

    @Test
    void liveFlutterwaveWebhookRejectsAmountTamperingAndCurrencyMismatch() {
        properties.setProvider("flutterwave");
        when(flutterwaveProvider.verifyWebhookSignature("star-flw-webhook-hash-2026")).thenReturn(true);

        GatewayPaymentIntent intent = buildPendingFeeIntent("STAR-FEE-TAMPER-1", new BigDecimal("500000"), GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE);
        when(intentRepository.findByTxRef("STAR-FEE-TAMPER-1")).thenReturn(Optional.of(intent));
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());

        // Case A: Attacker paid UGX 1,000 instead of required UGX 500,000
        when(flutterwaveProvider.verifyTransaction("STAR-FEE-TAMPER-1", "987654"))
                .thenReturn(new PaymentGatewayProvider.VerificationResult(
                        PaymentGatewayProvider.VerifiedStatus.SUCCESSFUL,
                        "STAR-FEE-TAMPER-1",
                        "987654",
                        "FLW-MOCK-1",
                        new BigDecimal("1000"),
                        "UGX",
                        "Approved"
                ));

        String body = """
                {"event":"charge.completed","data":{"id":987654,"tx_ref":"STAR-FEE-TAMPER-1","flw_ref":"FLW-MOCK-1","amount":1000,"currency":"UGX","status":"successful"}}
                """;
        BusinessValidationException amountEx = assertThrows(BusinessValidationException.class, () ->
                service.handleFlutterwaveWebhook("star-flw-webhook-hash-2026", body));
        assertEquals("AMOUNT_TAMPER_DETECTED", amountEx.getErrorCode());

        // Case B: Currency mismatch (USD instead of UGX)
        when(flutterwaveProvider.verifyTransaction("STAR-FEE-TAMPER-1", "987654"))
                .thenReturn(new PaymentGatewayProvider.VerificationResult(
                        PaymentGatewayProvider.VerifiedStatus.SUCCESSFUL,
                        "STAR-FEE-TAMPER-1",
                        "987654",
                        "FLW-MOCK-1",
                        new BigDecimal("500000"),
                        "USD",
                        "Approved"
                ));
        BusinessValidationException currEx = assertThrows(BusinessValidationException.class, () ->
                service.handleFlutterwaveWebhook("star-flw-webhook-hash-2026", body));
        assertEquals("CURRENCY_MISMATCH", currEx.getErrorCode());

        verify(studentPaymentRepository, never()).save(any());
    }

    @Test
    void parentFeeInitiationRoutesToSchoolSubaccountAndWebhookSettlesExactlyOnce() {
        properties.setProvider("flutterwave");
        Institution school = buildSchool("RS_TTJS_SUB_01", new BigDecimal("1.50"));
        Student student = buildStudent();
        StudentInvoice invoice = buildInvoice(new BigDecimal("600000"), new BigDecimal("200000"));

        when(intentRepository.findByIdempotencyKey("idem-parent-fee-1")).thenReturn(Optional.empty());
        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        when(parentLinkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolId)).thenReturn(Optional.of(student));
        when(invoiceRepository.findByIdAndInstitutionId(invoiceId, schoolId)).thenReturn(Optional.of(invoice));
        when(flutterwaveProvider.initiate(any())).thenReturn(new PaymentGatewayProvider.InitiationResult(
                true, "https://checkout.flutterwave.com/v3/hosted/pay/abc123", null, null, "Complete on Flutterwave", null
        ));

        StarPrincipal parent = new StarPrincipal(parentUserId, "parent@ttjs.ac.ug", "Simon", "Ssewakiryanga", schoolId, false, List.of("PARENT"), List.of(), UUID.randomUUID());
        GatewayPaymentIntentDto initiated = service.initiatePayment(parent, new InitiateGatewayPaymentRequest(
                GatewayPaymentIntent.PaymentScope.STUDENT_FEE,
                studentId,
                invoiceId,
                new BigDecimal("150000"),
                null,
                null,
                "MTN_MOMO",
                "+256772123456",
                "idem-parent-fee-1",
                "Term 1 installment"
        ));

        assertEquals("PENDING", initiated.status());
        assertEquals("FLUTTERWAVE", initiated.provider());
        assertEquals("RS_TTJS_SUB_01", initiated.subaccountId());
        assertEquals("https://checkout.flutterwave.com/v3/hosted/pay/abc123", initiated.checkoutUrl());

        // Capture saved intent and simulate verified Flutterwave webhook callback
        ArgumentCaptor<GatewayPaymentIntent> captor = ArgumentCaptor.forClass(GatewayPaymentIntent.class);
        verify(intentRepository, times(2)).save(captor.capture());
        GatewayPaymentIntent persistedIntent = captor.getValue();

        when(flutterwaveProvider.verifyWebhookSignature("star-flw-webhook-hash-2026")).thenReturn(true);
        when(webhookEventRepository.findByEventKey(any())).thenReturn(Optional.empty());
        when(intentRepository.findByTxRef(persistedIntent.getTxRef())).thenReturn(Optional.of(persistedIntent));
        when(flutterwaveProvider.verifyTransaction(persistedIntent.getTxRef(), "777888"))
                .thenReturn(new PaymentGatewayProvider.VerificationResult(
                        PaymentGatewayProvider.VerifiedStatus.SUCCESSFUL,
                        persistedIntent.getTxRef(),
                        "777888",
                        "FLW-UG-777888",
                        new BigDecimal("150000"),
                        "UGX",
                        "Approved"
                ));

        String webhookJson = """
                {"event":"charge.completed","data":{"id":777888,"tx_ref":"%s","flw_ref":"FLW-UG-777888","amount":150000,"currency":"UGX","status":"successful"}}
                """.formatted(persistedIntent.getTxRef());

        WebhookAckDto ack1 = service.handleFlutterwaveWebhook("star-flw-webhook-hash-2026", webhookJson);
        assertEquals("SETTLED", ack1.status());
        assertEquals(GatewayPaymentIntent.IntentStatus.COMPLETED, persistedIntent.getStatus());
        assertEquals(new BigDecimal("350000"), invoice.getAmountPaid());
        assertEquals(new BigDecimal("250000"), invoice.getBalance());
        assertEquals(StudentInvoice.Status.PARTIAL, invoice.getStatus());

        // Replay the exact same webhook -> must NOT double-credit invoice!
        WebhookAckDto ack2 = service.handleFlutterwaveWebhook("star-flw-webhook-hash-2026", webhookJson);
        assertEquals("ALREADY_SETTLED", ack2.status());
        assertEquals(new BigDecimal("350000"), invoice.getAmountPaid());
        verify(studentPaymentRepository, times(1)).save(any());
    }

    @Test
    void schoolAdminSubscriptionIntentHasNoSubaccountAndSandboxConfirmExtendsSubscription() {
        Institution school = buildSchool("RS_TTJS_SUB_01", new BigDecimal("2.00"));
        SubscriptionPlan plan = new SubscriptionPlan();
        setEntityId(plan, planId);
        plan.setPlanCode("PRO_TERMLY");
        plan.setPlanName("Pro Termly");
        plan.setBillingInterval(SubscriptionPlan.BillingInterval.TERMLY);
        plan.setPriceAmount(new BigDecimal("450000"));
        plan.setCurrencyCode("UGX");
        plan.setActive(true);

        when(intentRepository.findByIdempotencyKey("idem-sub-1")).thenReturn(Optional.empty());
        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        when(planRepository.findByPlanCodeIgnoreCase("PRO_TERMLY")).thenReturn(Optional.of(plan));
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan));
        when(subscriptionRepository.findLatestByInstitutionId(schoolId)).thenReturn(Optional.empty());

        StarPrincipal admin = new StarPrincipal(schoolAdminUserId, "admin@ttjs.ac.ug", "Head", "Admin", schoolId, false, List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID());
        GatewayPaymentIntentDto initiated = service.initiatePayment(admin, new InitiateGatewayPaymentRequest(
                GatewayPaymentIntent.PaymentScope.SUBSCRIPTION,
                null,
                null,
                null,
                "PRO_TERMLY",
                2,
                "AIRTEL_MONEY",
                "+256752111222",
                "idem-sub-1",
                "Two terms"
        ));

        assertEquals("SANDBOX", initiated.provider());
        assertEquals("PENDING", initiated.status());
        assertEquals(new BigDecimal("900000"), initiated.amountUgx());
        assertNull(initiated.subaccountId(), "Subscription payments must NEVER split to a school subaccount");

        ArgumentCaptor<GatewayPaymentIntent> captor = ArgumentCaptor.forClass(GatewayPaymentIntent.class);
        verify(intentRepository, times(2)).save(captor.capture());
        GatewayPaymentIntent savedIntent = captor.getValue();
        when(intentRepository.findByIdAndInstitutionId(savedIntent.getId(), schoolId)).thenReturn(Optional.of(savedIntent));

        GatewayPaymentIntentDto confirmed = service.confirmSandboxIntent(admin, savedIntent.getId());
        assertEquals("COMPLETED", confirmed.status());
        assertNotNull(confirmed.settledSubscriptionPaymentId());
        verify(subscriptionPaymentRepository, times(1)).save(any());
        verify(subscriptionRepository, times(1)).save(any());
    }

    @Test
    void sandboxConfirmIsHardBlockedForLiveFlutterwaveIntents() {
        GatewayPaymentIntent liveIntent = buildPendingFeeIntent("STAR-FEE-LIVE-1", new BigDecimal("100000"), GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE);
        setEntityId(liveIntent, UUID.randomUUID());
        liveIntent.setPayerUserId(parentUserId);

        when(intentRepository.findByIdAndInstitutionId(liveIntent.getId(), schoolId)).thenReturn(Optional.of(liveIntent));

        StarPrincipal parent = new StarPrincipal(parentUserId, "parent@ttjs.ac.ug", "Simon", "S", schoolId, false, List.of("PARENT"), List.of(), UUID.randomUUID());
        assertThrows(ForbiddenException.class, () -> service.confirmSandboxIntent(parent, liveIntent.getId()));
    }

    @Test
    void superAdminCanConfigureSchoolPayoutSubaccountAndSchoolAdminIsBlocked() {
        Institution school = buildSchool(null, BigDecimal.ZERO);
        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        when(institutionRepository.save(any(Institution.class))).thenAnswer(inv -> inv.getArgument(0));

        StarPrincipal superAdmin = new StarPrincipal(superAdminUserId, "superadmin@starplatform.ug", "Super", "Admin", null, true, List.of("SUPER_ADMIN"), List.of(), UUID.randomUUID());
        SchoolPayoutConfigDto updated = service.updateSchoolPayoutConfig(superAdmin, schoolId, new SchoolPayoutConfigRequest(
                "RS_NEW_SCHOOL_777",
                "Stanbic Bank Uganda",
                "****5678",
                new BigDecimal("1.75")
        ));
        assertTrue(updated.splitSettlementReady());
        assertEquals("RS_NEW_SCHOOL_777", updated.flutterwaveSubaccountId());
        assertEquals(new BigDecimal("1.75"), updated.platformFeePercent());

        StarPrincipal schoolAdmin = new StarPrincipal(schoolAdminUserId, "admin@ttjs.ac.ug", "Head", "Admin", schoolId, false, List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID());
        assertThrows(ForbiddenException.class, () -> service.getSchoolPayoutConfig(schoolAdmin, schoolId));
        assertThrows(ForbiddenException.class, () -> service.updateSchoolPayoutConfig(schoolAdmin, schoolId, new SchoolPayoutConfigRequest(
                "RS_HACK", "Bank", "****0000", BigDecimal.ZERO
        )));
    }

    private Institution buildSchool(String subaccountId, BigDecimal feePercent) {
        Institution school = new Institution();
        setEntityId(school, schoolId);
        school.setInstitutionCode("TTJS");
        school.setInstitutionName("T & T Junior School");
        school.setFlutterwaveSubaccountId(subaccountId);
        school.setPlatformFeePercent(feePercent);
        return school;
    }

    private Student buildStudent() {
        Student s = new Student();
        setEntityId(s, studentId);
        s.setInstitutionId(schoolId);
        s.setAdmissionNumber("TTJS-2026-0001");
        s.setFirstName("Grace");
        s.setLastName("Nankinga");
        return s;
    }

    private StudentInvoice buildInvoice(BigDecimal total, BigDecimal paid) {
        StudentInvoice inv = new StudentInvoice();
        setEntityId(inv, invoiceId);
        inv.setInstitutionId(schoolId);
        inv.setStudentId(studentId);
        inv.setInvoiceNumber("INV-2026-0001");
        inv.setFeeCategory("Tuition Fees");
        inv.setTotalAmount(total);
        inv.setAmountPaid(paid);
        inv.setCurrencyCode("UGX");
        inv.setStatus(paid.compareTo(BigDecimal.ZERO) > 0 ? StudentInvoice.Status.PARTIAL : StudentInvoice.Status.UNPAID);
        return inv;
    }

    private GatewayPaymentIntent buildPendingFeeIntent(String txRef, BigDecimal amount, GatewayPaymentIntent.GatewayProvider provider) {
        GatewayPaymentIntent intent = new GatewayPaymentIntent();
        intent.setInstitutionId(schoolId);
        intent.setPaymentScope(GatewayPaymentIntent.PaymentScope.STUDENT_FEE);
        intent.setPayerRole(GatewayPaymentIntent.PayerRole.PARENT);
        intent.setPayerUserId(parentUserId);
        intent.setStudentId(studentId);
        intent.setInvoiceId(invoiceId);
        intent.setProvider(provider);
        intent.setPaymentMethod("MTN_MOMO");
        intent.setAmountUgx(amount);
        intent.setCurrencyCode("UGX");
        intent.setTxRef(txRef);
        intent.setIdempotencyKey("idem-" + txRef);
        intent.setStatus(GatewayPaymentIntent.IntentStatus.PENDING);
        return intent;
    }

    private static void setEntityId(Object entity, UUID id) {
        Class<?> current = entity.getClass();
        while (current != null) {
            try {
                Field f = current.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entity, id);
                return;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (IllegalAccessException ex) {
                throw new RuntimeException(ex);
            }
        }
        throw new IllegalStateException("No id field on " + entity.getClass());
    }
}
