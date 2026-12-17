package com.starplatform.modules.payments.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.payments.config.PaymentGatewayProperties;
import com.starplatform.modules.payments.dto.PaymentGatewayDtos.GatewayConfigDto;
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
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionHistory;
import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPaymentRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.security.RlsSessionManager;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Option C: Production Flutterwave v3 & Sandbox Payment Gateway Orchestration Service.
 * Handles:
 * 1. Asynchronous PENDING payment initiation for:
 *    - Schools paying STAR PLATFORM (SUBSCRIPTION -> 100% platform settlement, no subaccount)
 *    - Parents & Students paying their School (STUDENT_FEE -> school's Flutterwave subaccount split)
 * 2. Signed Flutterwave webhook verification (constant-time `verif-hash` + mandatory server-to-server
 *    transaction re-verification checking status, tx_ref, currency, and amount >= expected).
 * 3. Atomic, idempotent settlement updating StudentInvoice/StudentPayment or Subscription/SubscriptionPayment
 *    exactly once.
 */
@Service
public class PaymentGatewayOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayOrchestrationService.class);

    private final PaymentGatewayProperties properties;
    private final FlutterwavePaymentProvider flutterwaveProvider;
    private final SandboxPaymentProvider sandboxProvider;
    private final GatewayPaymentIntentRepository intentRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final InstitutionRepository institutionRepository;
    private final StudentRepository studentRepository;
    private final ParentStudentLinkRepository parentLinkRepository;
    private final StudentInvoiceRepository invoiceRepository;
    private final StudentPaymentRepository studentPaymentRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionHistoryRepository subscriptionHistoryRepository;
    private final SubscriptionPaymentRepository subscriptionPaymentRepository;
    private final AuditService auditService;
    private final RlsSessionManager rlsSessionManager;
    private final ObjectMapper objectMapper;

    @Autowired
    public PaymentGatewayOrchestrationService(
            PaymentGatewayProperties properties,
            FlutterwavePaymentProvider flutterwaveProvider,
            SandboxPaymentProvider sandboxProvider,
            GatewayPaymentIntentRepository intentRepository,
            PaymentWebhookEventRepository webhookEventRepository,
            InstitutionRepository institutionRepository,
            StudentRepository studentRepository,
            ParentStudentLinkRepository parentLinkRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository studentPaymentRepository,
            SubscriptionPlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            SubscriptionHistoryRepository subscriptionHistoryRepository,
            SubscriptionPaymentRepository subscriptionPaymentRepository,
            AuditService auditService,
            RlsSessionManager rlsSessionManager,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.flutterwaveProvider = flutterwaveProvider;
        this.sandboxProvider = sandboxProvider;
        this.intentRepository = intentRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.institutionRepository = institutionRepository;
        this.studentRepository = studentRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.invoiceRepository = invoiceRepository;
        this.studentPaymentRepository = studentPaymentRepository;
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionHistoryRepository = subscriptionHistoryRepository;
        this.subscriptionPaymentRepository = subscriptionPaymentRepository;
        this.auditService = auditService;
        this.rlsSessionManager = rlsSessionManager;
        this.objectMapper = objectMapper;
    }

    public GatewayConfigDto getGatewayConfig() {
        PaymentGatewayProvider active = resolveActiveProvider();
        boolean isSandbox = active.providerType() == GatewayPaymentIntent.GatewayProvider.SANDBOX;
        return new GatewayConfigDto(
                active.providerType().name(),
                properties.getFlutterwave().isConfigured(),
                isSandbox,
                "UGX",
                List.of("MTN_MOMO", "AIRTEL_MONEY", "CARD", "BANK_TRANSFER")
        );
    }

    @Transactional
    public GatewayPaymentIntentDto initiatePayment(StarPrincipal principal, InitiateGatewayPaymentRequest req) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        UUID payerUserId = principal.userId();

        String normalizedKey = req.idempotencyKey() != null ? req.idempotencyKey().trim() : "";
        if (normalizedKey.isEmpty()) {
            throw new BusinessValidationException("IDEMPOTENCY_KEY_REQUIRED", "An idempotency key is required");
        }

        // 1. Idempotency replay protection
        Optional<GatewayPaymentIntent> existingOpt = intentRepository.findByIdempotencyKey(normalizedKey);
        if (existingOpt.isPresent()) {
            GatewayPaymentIntent existing = existingOpt.get();
            if (!institutionId.equals(existing.getInstitutionId())
                    || !payerUserId.equals(existing.getPayerUserId())
                    || req.paymentScope() != existing.getPaymentScope()) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_CONFLICT",
                        "This idempotency key was already used for a different payment request"
                );
            }
            return toDto(existing, "Existing payment intent returned (idempotent replay).", true);
        }

        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));

        PaymentGatewayProvider provider = resolveActiveProvider();
        String method = req.paymentMethod().trim().toUpperCase();
        String payerName = ((principal.firstName() != null ? principal.firstName() : "") + " "
                + (principal.lastName() != null ? principal.lastName() : "")).trim();
        if (payerName.isBlank()) payerName = "STAR PLATFORM Payer";

        GatewayPaymentIntent intent = new GatewayPaymentIntent();
        intent.setInstitutionId(institutionId);
        intent.setPaymentScope(req.paymentScope());
        intent.setPayerUserId(payerUserId);
        intent.setProvider(provider.providerType());
        intent.setPaymentMethod(method);
        intent.setIdempotencyKey(normalizedKey);
        intent.setPayerPhone(StringUtils.hasText(req.payerPhone()) ? req.payerPhone().trim() : null);
        intent.setPayerEmail(principal.email());
        intent.setStatus(GatewayPaymentIntent.IntentStatus.PENDING);

        String title;
        String description;

        if (req.paymentScope() == GatewayPaymentIntent.PaymentScope.SUBSCRIPTION) {
            if (!hasRole(principal, "SCHOOL_ADMIN")) {
                throw new ForbiddenException("Only School Administrators can pay STAR PLATFORM subscriptions");
            }
            if (!StringUtils.hasText(req.planCode())) {
                throw new BusinessValidationException("PLAN_CODE_REQUIRED", "Subscription planCode is required");
            }
            SubscriptionPlan plan = planRepository.findByPlanCodeIgnoreCase(req.planCode().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Subscription plan not found"));
            if (!plan.isActive() || plan.getPriceAmount() == null
                    || plan.getPriceAmount().compareTo(BigDecimal.ZERO) <= 0
                    || plan.getBillingInterval() == SubscriptionPlan.BillingInterval.FREE) {
                throw new BusinessValidationException("PAID_PLAN_REQUIRED", "Please select an active paid UGX subscription plan");
            }
            int periods = req.billingPeriods() != null && req.billingPeriods() > 0 ? req.billingPeriods() : 1;
            BigDecimal totalUgx = plan.getPriceAmount().multiply(BigDecimal.valueOf(periods));

            intent.setPayerRole(GatewayPaymentIntent.PayerRole.SCHOOL_ADMIN);
            intent.setSubscriptionPlanId(plan.getId());
            intent.setBillingPeriods(periods);
            intent.setAmountUgx(totalUgx);
            intent.setCurrencyCode(StringUtils.hasText(plan.getCurrencyCode()) ? plan.getCurrencyCode().trim() : "UGX");
            // SUBSCRIPTION payments settle 100% into YOUR STAR PLATFORM account (NEVER split to school subaccount)
            intent.setSubaccountId(null);
            intent.setPlatformFeePercent(BigDecimal.ZERO);
            intent.setTxRef(generateTxRef("STAR-SUB"));

            title = "STAR PLATFORM Subscription";
            description = school.getInstitutionName() + " — " + plan.getPlanName() + " (" + periods + "x " + plan.getBillingInterval().name() + ")";
        } else {
            // STUDENT_FEE: strictly Parent (linked child) or Student (own account)
            Student targetStudent;
            if (hasRole(principal, "STUDENT")) {
                targetStudent = studentRepository.findByUserIdAndInstitutionId(payerUserId, institutionId)
                        .orElseThrow(() -> new ResourceNotFoundException("STUDENT_PROFILE_NOT_LINKED", "No student profile linked to your login"));
                intent.setPayerRole(GatewayPaymentIntent.PayerRole.STUDENT);
            } else if (hasRole(principal, "PARENT")) {
                if (req.studentId() == null) {
                    throw new BusinessValidationException("STUDENT_ID_REQUIRED", "studentId is required for parent fee payments");
                }
                boolean linked = parentLinkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                        institutionId, payerUserId, req.studentId(), ParentStudentLink.Status.ACTIVE);
                if (!linked) {
                    throw new ForbiddenException("You are not authorized to pay fees for this student");
                }
                targetStudent = studentRepository.findByIdAndInstitutionId(req.studentId(), institutionId)
                        .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Linked student not found"));
                intent.setPayerRole(GatewayPaymentIntent.PayerRole.PARENT);
            } else {
                throw new ForbiddenException("Only signed-in Parents or Students can initiate school fee gateway payments");
            }

            if (req.invoiceId() == null) {
                throw new BusinessValidationException("INVOICE_ID_REQUIRED", "invoiceId is required for student fee payments");
            }
            StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(req.invoiceId(), institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Student invoice not found"));
            if (!targetStudent.getId().equals(invoice.getStudentId())) {
                throw new ForbiddenException("Invoice does not belong to the specified student");
            }
            if (invoice.getStatus() == StudentInvoice.Status.PAID || invoice.getStatus() == StudentInvoice.Status.CANCELLED) {
                throw new BusinessValidationException("INVOICE_CLOSED", "Invoice is already " + invoice.getStatus().name());
            }
            BigDecimal amount = req.amount() != null ? req.amount() : invoice.getBalance();
            if (amount.compareTo(BigDecimal.ONE) < 0) {
                throw new BusinessValidationException("INVALID_PAYMENT_AMOUNT", "Payment amount must be at least 1 UGX");
            }
            if (amount.compareTo(invoice.getBalance()) > 0) {
                throw new BusinessValidationException(
                        "PAYMENT_EXCEEDS_BALANCE",
                        "Payment amount exceeds remaining invoice balance of UGX " + invoice.getBalance().toPlainString()
                );
            }

            intent.setStudentId(targetStudent.getId());
            intent.setInvoiceId(invoice.getId());
            intent.setAmountUgx(amount);
            intent.setCurrencyCode(StringUtils.hasText(invoice.getCurrencyCode()) ? invoice.getCurrencyCode().trim() : "UGX");
            // Multi-School Split Settlement: route student/parent fee payments to the school's verified subaccount
            intent.setSubaccountId(StringUtils.hasText(school.getFlutterwaveSubaccountId()) ? school.getFlutterwaveSubaccountId().trim() : null);
            intent.setPlatformFeePercent(school.getPlatformFeePercent() != null ? school.getPlatformFeePercent() : BigDecimal.ZERO);
            intent.setTxRef(generateTxRef("STAR-FEE"));

            title = school.getInstitutionName() + " — School Fees";
            description = invoice.getFeeCategory() + " (" + invoice.getInvoiceNumber() + ") for "
                    + targetStudent.getFirstName() + " " + targetStudent.getLastName();
        }

        GatewayPaymentIntent saved = intentRepository.save(intent);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("intent_id", saved.getId().toString());
        metadata.put("institution_id", institutionId.toString());
        metadata.put("payment_scope", saved.getPaymentScope().name());
        metadata.put("payer_role", saved.getPayerRole().name());

        PaymentGatewayProvider.InitiationResult initRes = provider.initiate(new PaymentGatewayProvider.InitiationCommand(
                saved.getTxRef(),
                saved.getAmountUgx(),
                saved.getCurrencyCode(),
                saved.getPaymentMethod(),
                payerName,
                saved.getPayerEmail(),
                saved.getPayerPhone(),
                title,
                description,
                saved.getSubaccountId(),
                saved.getPlatformFeePercent(),
                metadata
        ));

        if (!initRes.accepted()) {
            saved.setStatus(GatewayPaymentIntent.IntentStatus.FAILED);
            saved.setFailureReason(initRes.errorMessage());
            saved.setUpdatedAt(Instant.now());
            intentRepository.save(saved);
            throw new BusinessValidationException("GATEWAY_INITIATION_FAILED", initRes.errorMessage());
        }

        saved.setCheckoutUrl(initRes.checkoutUrl());
        saved.setProviderTxId(initRes.providerTxId());
        saved.setProviderFlwRef(initRes.providerFlwRef());
        saved.setUpdatedAt(Instant.now());
        saved = intentRepository.save(saved);

        return toDto(saved, initRes.instructions(), false);
    }

    @Transactional(readOnly = true)
    public GatewayPaymentIntentDto getIntentStatus(StarPrincipal principal, UUID intentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        GatewayPaymentIntent intent = intentRepository.findByIdAndInstitutionId(intentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_INTENT_NOT_FOUND", "Payment transaction not found"));
        if (!principal.superAdmin() && !hasRole(principal, "SCHOOL_ADMIN")
                && !principal.userId().equals(intent.getPayerUserId())) {
            throw new ForbiddenException("You can only view your own payment transactions");
        }
        return toDto(intent, null, false);
    }

    @Transactional
    public GatewayPaymentIntentDto verifyIntentStatus(StarPrincipal principal, UUID intentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        GatewayPaymentIntent intent = intentRepository.findByIdAndInstitutionId(intentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_INTENT_NOT_FOUND", "Payment transaction not found"));
        if (!principal.superAdmin() && !hasRole(principal, "SCHOOL_ADMIN")
                && !principal.userId().equals(intent.getPayerUserId())) {
            throw new ForbiddenException("You can only verify your own payment transactions");
        }
        if (intent.getStatus() == GatewayPaymentIntent.IntentStatus.COMPLETED) {
            return toDto(intent, "Payment already verified and settled.", true);
        }

        PaymentGatewayProvider provider = providerFor(intent.getProvider());
        PaymentGatewayProvider.VerificationResult verification =
                provider.verifyTransaction(intent.getTxRef(), intent.getProviderTxId());

        if (verification.status() == PaymentGatewayProvider.VerifiedStatus.SUCCESSFUL) {
            validateVerifiedAmounts(intent, verification.txRef(), verification.verifiedCurrency(), verification.verifiedAmount());
            settleIntentAtomically(intent, verification.providerTxId(), verification.providerFlwRef());
            return toDto(intent, "Payment verified with gateway and settled successfully.", false);
        }

        if (verification.status() == PaymentGatewayProvider.VerifiedStatus.FAILED) {
            intent.setStatus(GatewayPaymentIntent.IntentStatus.FAILED);
            intent.setFailureReason(verification.failureReason());
            intent.setUpdatedAt(Instant.now());
            intentRepository.save(intent);
            return toDto(intent, "Payment failed at gateway.", false);
        }

        return toDto(intent, verification.failureReason() != null
                ? verification.failureReason()
                : "Payment is still awaiting confirmation from Mobile Money / Flutterwave.", false);
    }

    /**
     * Strictly sandbox-only helper allowing local/staging testing of the async
     * PENDING -> COMPLETED settlement flow without live Flutterwave keys.
     * Hard-blocked with 403 Forbidden for live FLUTTERWAVE intents.
     */
    @Transactional
    public GatewayPaymentIntentDto confirmSandboxIntent(StarPrincipal principal, UUID intentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        GatewayPaymentIntent intent = intentRepository.findByIdAndInstitutionId(intentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_INTENT_NOT_FOUND", "Payment transaction not found"));
        if (intent.getProvider() != GatewayPaymentIntent.GatewayProvider.SANDBOX) {
            throw new ForbiddenException("Sandbox confirmation is disabled for live Flutterwave payments — wait for verified webhook");
        }
        if (!principal.superAdmin() && !principal.userId().equals(intent.getPayerUserId())) {
            throw new ForbiddenException("You can only confirm your own sandbox payment");
        }
        if (intent.getStatus() == GatewayPaymentIntent.IntentStatus.COMPLETED) {
            return toDto(intent, "Sandbox payment already confirmed and settled.", true);
        }
        settleIntentAtomically(
                intent,
                intent.getProviderTxId() != null ? intent.getProviderTxId() : "SBX-CONFIRMED",
                intent.getProviderFlwRef() != null ? intent.getProviderFlwRef() : "FLW-SBX-" + intent.getTxRef()
        );
        return toDto(intent, "Sandbox payment confirmed and settled! Receipt PDF is ready.", false);
    }

    /**
     * Public Flutterwave v3 Webhook receiver:
     * 1. Validates `verif-hash` in constant time (401 Unauthorized on mismatch).
     * 2. Deduplicates retries via `payment_webhook_events`.
     * 3. For live FLUTTERWAVE intents, performs mandatory server-to-server `/v3/transactions/{id}/verify`
     *    validation of status, tx_ref, currency, and amount >= expected UGX.
     * 4. Settles invoice or subscription atomically exactly once.
     */
    @Transactional
    public WebhookAckDto handleFlutterwaveWebhook(String verifHashHeader, String rawBody) {
        PaymentGatewayProvider active = resolveActiveProvider();
        boolean signatureOk = active.verifyWebhookSignature(verifHashHeader);
        if (!signatureOk) {
            log.warn("Rejected Flutterwave webhook due to invalid or missing verif-hash header");
            throw new UnauthorizedException("Invalid webhook signature");
        }

        // Elevate transaction-local RLS context ONLY AFTER cryptographic signature verification
        if (rlsSessionManager != null) {
            rlsSessionManager.applyContext(null, null, true);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new BusinessValidationException("INVALID_WEBHOOK_PAYLOAD", "Malformed JSON webhook body");
        }

        String eventType = root.path("event").asText("charge.completed");
        JsonNode data = root.path("data");
        String txRef = data.path("tx_ref").asText("");
        String providerTxId = data.path("id").asText("");
        String flwRef = data.path("flw_ref").asText("");
        String statusStr = data.path("status").asText("").trim().toLowerCase();
        BigDecimal payloadAmount = data.has("amount") && !data.path("amount").isNull()
                ? new BigDecimal(data.path("amount").asText("0"))
                : null;
        String payloadCurrency = data.path("currency").asText("");

        if (!StringUtils.hasText(txRef)) {
            return new WebhookAckDto("IGNORED", "", "Missing tx_ref in webhook payload");
        }

        String eventKey = "FLUTTERWAVE:" + eventType + ":" + txRef + ":" + providerTxId + ":" + statusStr;
        Optional<PaymentWebhookEvent> dupEvent = webhookEventRepository.findByEventKey(eventKey);
        if (dupEvent.isPresent() && "PROCESSED".equals(dupEvent.get().getProcessingStatus())) {
            return new WebhookAckDto("DUPLICATE_IGNORED", txRef, "Webhook event already processed");
        }

        PaymentWebhookEvent eventLog = dupEvent.orElseGet(PaymentWebhookEvent::new);
        eventLog.setProvider(active.providerType().name());
        eventLog.setEventKey(eventKey);
        eventLog.setEventType(eventType);
        eventLog.setTxRef(txRef);
        eventLog.setProviderTxId(providerTxId);
        eventLog.setSignatureValid(true);
        eventLog.setPayloadSummary("status=" + statusStr + ",amount=" + payloadAmount + ",currency=" + payloadCurrency);

        Optional<GatewayPaymentIntent> intentOpt = intentRepository.findByTxRef(txRef);
        if (intentOpt.isEmpty()) {
            eventLog.setProcessingStatus("IGNORED");
            webhookEventRepository.save(eventLog);
            return new WebhookAckDto("IGNORED", txRef, "No matching payment intent for tx_ref");
        }

        GatewayPaymentIntent intent = intentOpt.get();
        if (intent.getStatus() == GatewayPaymentIntent.IntentStatus.COMPLETED) {
            eventLog.setProcessingStatus("PROCESSED");
            webhookEventRepository.save(eventLog);
            return new WebhookAckDto("ALREADY_SETTLED", txRef, "Payment intent already settled");
        }

        if ("failed".equals(statusStr) || "cancelled".equals(statusStr)) {
            intent.setStatus(GatewayPaymentIntent.IntentStatus.FAILED);
            intent.setFailureReason(data.path("processor_response").asText("Payment failed via webhook"));
            intent.setUpdatedAt(Instant.now());
            intentRepository.save(intent);
            eventLog.setProcessingStatus("PROCESSED");
            webhookEventRepository.save(eventLog);
            return new WebhookAckDto("FAILED_RECORDED", txRef, "Payment failure recorded");
        }

        if (!"successful".equals(statusStr) && !"completed".equals(statusStr)) {
            eventLog.setProcessingStatus("IGNORED");
            webhookEventRepository.save(eventLog);
            return new WebhookAckDto("PENDING", txRef, "Non-terminal webhook status: " + statusStr);
        }

        // Mandatory server-to-server verification when intent used live Flutterwave
        String verifiedTxId = providerTxId;
        String verifiedFlwRef = flwRef;
        if (intent.getProvider() == GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE) {
            PaymentGatewayProvider.VerificationResult verification =
                    flutterwaveProvider.verifyTransaction(txRef, providerTxId);
            if (verification.status() != PaymentGatewayProvider.VerifiedStatus.SUCCESSFUL) {
                eventLog.setProcessingStatus("FAILED");
                webhookEventRepository.save(eventLog);
                throw new BusinessValidationException(
                        "FLUTTERWAVE_VERIFY_FAILED",
                        "Server-to-server Flutterwave verification did not confirm success: " + verification.status()
                );
            }
            validateVerifiedAmounts(intent, verification.txRef(), verification.verifiedCurrency(), verification.verifiedAmount());
            verifiedTxId = verification.providerTxId();
            verifiedFlwRef = verification.providerFlwRef();
        } else {
            validateVerifiedAmounts(intent, txRef, payloadCurrency, payloadAmount);
        }

        settleIntentAtomically(intent, verifiedTxId, verifiedFlwRef);
        eventLog.setProcessingStatus("PROCESSED");
        webhookEventRepository.save(eventLog);

        return new WebhookAckDto("SETTLED", txRef, "Payment verified and settled");
    }

    // ─── Super Admin Multi-School Payout Subaccount Configuration ─────────────

    @Transactional(readOnly = true)
    public SchoolPayoutConfigDto getSchoolPayoutConfig(StarPrincipal principal, UUID institutionId) {
        if (principal == null || !principal.superAdmin()) {
            throw new ForbiddenException("Super Admin privileges required");
        }
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));
        return toPayoutDto(school);
    }

    @Transactional
    public SchoolPayoutConfigDto updateSchoolPayoutConfig(
            StarPrincipal principal,
            UUID institutionId,
            SchoolPayoutConfigRequest req
    ) {
        if (principal == null || !principal.superAdmin()) {
            throw new ForbiddenException("Super Admin privileges required");
        }
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));

        school.setFlutterwaveSubaccountId(StringUtils.hasText(req.flutterwaveSubaccountId()) ? req.flutterwaveSubaccountId().trim() : null);
        school.setSettlementBankName(StringUtils.hasText(req.settlementBankName()) ? req.settlementBankName().trim() : null);
        school.setSettlementAccountMasked(StringUtils.hasText(req.settlementAccountMasked()) ? req.settlementAccountMasked().trim() : null);
        school.setPlatformFeePercent(req.platformFeePercent() != null ? req.platformFeePercent() : BigDecimal.ZERO);

        Institution saved = institutionRepository.save(school);
        if (auditService != null) {
            auditService.record(
                    institutionId,
                    principal.userId(),
                    "SCHOOL_PAYOUT_SUBACCOUNT_UPDATED",
                    "Institution",
                    institutionId,
                    AuditLog.AuditLevel.INFO,
                    "Updated Flutterwave payout subaccount configuration for " + saved.getInstitutionName(),
                    null,
                    Map.of(
                            "subaccountConfigured", StringUtils.hasText(saved.getFlutterwaveSubaccountId()),
                            "platformFeePercent", saved.getPlatformFeePercent().toPlainString()
                    )
            );
        }
        return toPayoutDto(saved);
    }

    // ─── Internal Atomic Settlement & Validation ──────────────────────────────

    private void validateVerifiedAmounts(
            GatewayPaymentIntent intent,
            String verifiedTxRef,
            String verifiedCurrency,
            BigDecimal verifiedAmount
    ) {
        if (!intent.getTxRef().equals(verifiedTxRef)) {
            throw new BusinessValidationException("TX_REF_MISMATCH", "Verified tx_ref does not match payment intent");
        }
        String expectedCurr = intent.getCurrencyCode().trim();
        if (!StringUtils.hasText(verifiedCurrency) || !expectedCurr.equalsIgnoreCase(verifiedCurrency.trim())) {
            throw new BusinessValidationException(
                    "CURRENCY_MISMATCH",
                    "Expected currency " + expectedCurr + " but gateway reported " + verifiedCurrency
            );
        }
        if (verifiedAmount == null || verifiedAmount.compareTo(intent.getAmountUgx()) < 0) {
            throw new BusinessValidationException(
                    "AMOUNT_TAMPER_DETECTED",
                    "Verified gateway amount (" + verifiedAmount + ") is less than required UGX " + intent.getAmountUgx().toPlainString()
            );
        }
    }

    private void settleIntentAtomically(GatewayPaymentIntent intent, String providerTxId, String providerFlwRef) {
        if (intent.getStatus() == GatewayPaymentIntent.IntentStatus.COMPLETED) {
            return;
        }
        Instant now = Instant.now();
        String settlementRef = StringUtils.hasText(providerFlwRef)
                ? providerFlwRef
                : (StringUtils.hasText(providerTxId) ? providerTxId : intent.getTxRef());

        if (intent.getPaymentScope() == GatewayPaymentIntent.PaymentScope.STUDENT_FEE) {
            StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(intent.getInvoiceId(), intent.getInstitutionId())
                    .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Invoice not found during settlement"));

            String studentIdempKey = "gw-" + intent.getId();
            Optional<StudentPayment> existingPay = studentPaymentRepository
                    .findByInstitutionIdAndIdempotencyKey(intent.getInstitutionId(), studentIdempKey);

            StudentPayment settledPay;
            if (existingPay.isPresent()) {
                settledPay = existingPay.get();
            } else {
                long seq = studentPaymentRepository.countByInstitutionId(intent.getInstitutionId()) + 1;
                String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
                String receiptNo = String.format("FP-%d-%05d-%s", Year.now().getValue(), seq, suffix);

                StudentPayment p = new StudentPayment();
                p.setInstitutionId(intent.getInstitutionId());
                p.setInvoiceId(invoice.getId());
                p.setStudentId(intent.getStudentId());
                if (intent.getPayerRole() == GatewayPaymentIntent.PayerRole.PARENT) {
                    p.setParentUserId(intent.getPayerUserId());
                    p.setPayerRole(StudentPayment.PayerRole.PARENT);
                } else {
                    p.setPayerRole(StudentPayment.PayerRole.STUDENT);
                }
                p.setRecordedBy(intent.getPayerUserId());
                p.setPayerPhone(intent.getPayerPhone());
                p.setReceiptNumber(receiptNo);
                p.setAmountPaid(intent.getAmountUgx());
                p.setCurrencyCode(intent.getCurrencyCode().trim());
                p.setPaymentMethod(mapToStudentPaymentMethod(intent.getPaymentMethod()));
                p.setProviderReference(settlementRef);
                p.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);
                p.setIdempotencyKey(studentIdempKey);
                p.setPaymentDate(LocalDate.now());
                p.setNotes("Verified " + intent.getProvider().name() + " payment (" + intent.getTxRef() + ")");

                settledPay = studentPaymentRepository.save(p);

                BigDecimal newPaid = invoice.getAmountPaid().add(intent.getAmountUgx());
                invoice.setAmountPaid(newPaid.min(invoice.getTotalAmount()));
                invoice.setStatus(invoice.getAmountPaid().compareTo(invoice.getTotalAmount()) >= 0
                        ? StudentInvoice.Status.PAID
                        : StudentInvoice.Status.PARTIAL);
                invoiceRepository.save(invoice);
            }
            intent.setSettledStudentPaymentId(settledPay.getId());
        } else {
            Institution school = institutionRepository.findById(intent.getInstitutionId())
                    .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));
            SubscriptionPlan plan = planRepository.findById(intent.getSubscriptionPlanId())
                    .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Subscription plan not found"));

            String subIdempKey = "gw-" + intent.getId();
            Optional<SubscriptionPayment> existingSubPay = subscriptionPaymentRepository.findByIdempotencyKey(subIdempKey);

            SubscriptionPayment settledSubPay;
            if (existingSubPay.isPresent()) {
                settledSubPay = existingSubPay.get();
            } else {
                int totalDays = durationDaysFor(plan) * Math.max(1, intent.getBillingPeriods());
                Optional<Subscription> latestOpt = subscriptionRepository.findLatestByInstitutionId(intent.getInstitutionId());
                Subscription savedSub;
                UUID prevPlanId = null;

                if (latestOpt.isPresent()) {
                    Subscription sub = latestOpt.get();
                    prevPlanId = sub.getPlan() != null ? sub.getPlan().getId() : null;
                    Instant baseDate = (sub.getEndsAt() != null && sub.getEndsAt().isAfter(now)) ? sub.getEndsAt() : now;
                    sub.setPlan(plan);
                    sub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
                    sub.setEndsAt(baseDate.plus(totalDays, ChronoUnit.DAYS));
                    savedSub = subscriptionRepository.save(sub);
                } else {
                    Subscription sub = new Subscription();
                    sub.setInstitution(school);
                    sub.setPlan(plan);
                    sub.setStatus(Subscription.SubscriptionStatus.ACTIVE);
                    sub.setStartsAt(now);
                    sub.setEndsAt(now.plus(totalDays, ChronoUnit.DAYS));
                    sub.setAutoRenew(false);
                    savedSub = subscriptionRepository.save(sub);
                }

                SubscriptionHistory hist = new SubscriptionHistory();
                hist.setSubscriptionId(savedSub.getId());
                hist.setInstitutionId(intent.getInstitutionId());
                hist.setPreviousPlanId(prevPlanId);
                hist.setNewPlanId(plan.getId());
                hist.setChangeReason("Gateway verified subscription checkout (" + intent.getTxRef() + ")");
                hist.setChangedBy(intent.getPayerUserId());
                subscriptionHistoryRepository.save(hist);

                long seq = subscriptionPaymentRepository.count() + 1;
                String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
                String receiptNo = String.format("SP-SUB-%d-%05d-%s", Year.now().getValue(), seq, suffix);

                SubscriptionPayment sp = new SubscriptionPayment();
                sp.setInstitutionId(intent.getInstitutionId());
                sp.setSubscriptionId(savedSub.getId());
                sp.setSubscriptionPlanId(plan.getId());
                sp.setAmountUgx(intent.getAmountUgx());
                sp.setCurrencyCode(intent.getCurrencyCode().trim());
                sp.setPaymentMethod(mapToSubscriptionPaymentMethod(intent.getPaymentMethod()));
                sp.setPayerPhone(intent.getPayerPhone());
                sp.setPaymentStatus(SubscriptionPayment.PaymentStatus.COMPLETED);
                sp.setProviderReference(settlementRef);
                sp.setIdempotencyKey(subIdempKey);
                sp.setReceiptNumber(receiptNo);
                sp.setPaidBy(intent.getPayerUserId());
                sp.setNotes("Verified " + intent.getProvider().name() + " payment (" + intent.getTxRef() + ")");
                sp.setPaidAt(now);
                settledSubPay = subscriptionPaymentRepository.save(sp);
            }
            intent.setSettledSubscriptionPaymentId(settledSubPay.getId());
        }

        intent.setStatus(GatewayPaymentIntent.IntentStatus.COMPLETED);
        intent.setProviderTxId(providerTxId);
        intent.setProviderFlwRef(providerFlwRef);
        intent.setWebhookVerifiedAt(now);
        intent.setUpdatedAt(now);
        intentRepository.save(intent);

        if (auditService != null) {
            auditService.record(
                    intent.getInstitutionId(),
                    intent.getPayerUserId(),
                    "GATEWAY_PAYMENT_SETTLED",
                    "GatewayPaymentIntent",
                    intent.getId(),
                    AuditLog.AuditLevel.SUCCESS,
                    "Settled " + intent.getProvider().name() + " " + intent.getPaymentScope().name()
                            + " payment (" + intent.getTxRef() + ", UGX " + intent.getAmountUgx().toPlainString() + ")",
                    null,
                    Map.of(
                            "txRef", intent.getTxRef(),
                            "provider", intent.getProvider().name(),
                            "subaccountId", intent.getSubaccountId() != null ? intent.getSubaccountId() : "PLATFORM_MAIN"
                    )
            );
        }
    }

    private PaymentGatewayProvider resolveActiveProvider() {
        String configured = properties.getProvider() != null ? properties.getProvider().trim().toUpperCase() : "SANDBOX";
        if ("FLUTTERWAVE".equals(configured) && properties.getFlutterwave().isConfigured()) {
            return flutterwaveProvider;
        }
        return sandboxProvider;
    }

    private PaymentGatewayProvider providerFor(GatewayPaymentIntent.GatewayProvider type) {
        return type == GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE ? flutterwaveProvider : sandboxProvider;
    }

    private StudentPayment.PaymentMethod mapToStudentPaymentMethod(String method) {
        return switch (method.toUpperCase()) {
            case "MTN_MOMO", "AIRTEL_MONEY", "MOBILE_MONEY" -> StudentPayment.PaymentMethod.MOBILE_MONEY;
            case "BANK_TRANSFER" -> StudentPayment.PaymentMethod.BANK_TRANSFER;
            case "CASH" -> StudentPayment.PaymentMethod.CASH;
            default -> StudentPayment.PaymentMethod.ONLINE;
        };
    }

    private SubscriptionPayment.PaymentMethod mapToSubscriptionPaymentMethod(String method) {
        try {
            return SubscriptionPayment.PaymentMethod.valueOf(method.toUpperCase());
        } catch (Exception ignored) {
            return SubscriptionPayment.PaymentMethod.ONLINE;
        }
    }

    private int durationDaysFor(SubscriptionPlan plan) {
        return switch (plan.getBillingInterval()) {
            case MONTHLY -> 30;
            case TERMLY -> 120;
            case YEARLY -> 365;
            case FREE -> 0;
        };
    }

    private boolean hasRole(StarPrincipal principal, String role) {
        return principal != null && principal.roles() != null
                && principal.roles().stream().anyMatch(r -> role.equalsIgnoreCase(r));
    }

    private String generateTxRef(String prefix) {
        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        return prefix + "-" + Year.now().getValue() + "-" + rand;
    }

    private SchoolPayoutConfigDto toPayoutDto(Institution s) {
        return new SchoolPayoutConfigDto(
                s.getId(),
                s.getInstitutionCode(),
                s.getInstitutionName(),
                s.getFlutterwaveSubaccountId(),
                s.getSettlementBankName(),
                s.getSettlementAccountMasked(),
                s.getPlatformFeePercent() != null ? s.getPlatformFeePercent() : BigDecimal.ZERO,
                StringUtils.hasText(s.getFlutterwaveSubaccountId())
        );
    }

    private GatewayPaymentIntentDto toDto(GatewayPaymentIntent i, String instructions, boolean replay) {
        return new GatewayPaymentIntentDto(
                i.getId(),
                i.getInstitutionId(),
                i.getPaymentScope().name(),
                i.getPayerRole().name(),
                i.getStudentId(),
                i.getInvoiceId(),
                i.getSubscriptionPlanId(),
                i.getBillingPeriods(),
                i.getProvider().name(),
                i.getPaymentMethod(),
                i.getTxRef(),
                i.getAmountUgx(),
                i.getCurrencyCode().trim(),
                i.getPayerPhone(),
                i.getSubaccountId(),
                i.getPlatformFeePercent(),
                i.getStatus().name(),
                i.getCheckoutUrl(),
                i.getProviderTxId(),
                i.getProviderFlwRef(),
                i.getFailureReason(),
                i.getSettledStudentPaymentId(),
                i.getSettledSubscriptionPaymentId(),
                instructions,
                replay,
                i.getWebhookVerifiedAt(),
                i.getCreatedAt()
        );
    }
}
