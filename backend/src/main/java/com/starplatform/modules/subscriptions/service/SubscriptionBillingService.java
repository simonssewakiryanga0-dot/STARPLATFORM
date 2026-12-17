package com.starplatform.modules.subscriptions.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SchoolBillingOverviewDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutResultDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionPaymentDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SuperAdminSubscriptionRevenueDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EffectiveEntitlementsDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.PlanDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.entity.SubscriptionHistory;
import com.starplatform.modules.subscriptions.entity.SubscriptionPayment;
import com.starplatform.modules.subscriptions.entity.SubscriptionPlan;
import com.starplatform.modules.subscriptions.repository.SubscriptionHistoryRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPaymentRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionPlanRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Stage 1 SaaS Subscription Billing service:
 * - School Admins view their current plan, expiry, available UGX plans, pay STAR PLATFORM
 *   with idempotency protection, auto-activate/extend their subscription, and download official PDF receipts.
 * - Super Admin views STAR PLATFORM's own subscription revenue ledger (Schools -> STAR PLATFORM)
 *   cleanly separated from individual school fee collections.
 */
@Service
public class SubscriptionBillingService {

    private final InstitutionRepository institutionRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionHistoryRepository historyRepository;
    private final SubscriptionPaymentRepository paymentRepository;
    private final SubscriptionService subscriptionService;
    private final SubscriptionReceiptPdfGenerator pdfGenerator;
    private final AuditService auditService;

    public SubscriptionBillingService(
            InstitutionRepository institutionRepository,
            SubscriptionPlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            SubscriptionHistoryRepository historyRepository,
            SubscriptionPaymentRepository paymentRepository,
            SubscriptionService subscriptionService,
            SubscriptionReceiptPdfGenerator pdfGenerator,
            AuditService auditService
    ) {
        this.institutionRepository = institutionRepository;
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.historyRepository = historyRepository;
        this.paymentRepository = paymentRepository;
        this.subscriptionService = subscriptionService;
        this.pdfGenerator = pdfGenerator;
        this.auditService = auditService;
    }

    public record GeneratedSubscriptionReceipt(byte[] content, String filename) {
    }

    @Transactional(readOnly = true)
    public SchoolBillingOverviewDto getSchoolBillingOverview(StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));

        Instant now = Instant.now();
        SubscriptionDto currentSub = subscriptionRepository.findLatestByInstitutionId(institutionId)
                .map(s -> SubscriptionDto.from(s, now))
                .orElse(null);
        EffectiveEntitlementsDto entitlements = subscriptionService.getEffectiveEntitlements(institutionId);

        List<SubscriptionPlan> allPlans = planRepository.findAllByOrderByPriceAmountAsc();
        Map<UUID, SubscriptionPlan> plansById = allPlans.stream()
                .collect(Collectors.toMap(SubscriptionPlan::getId, Function.identity(), (a, b) -> a));

        List<PlanDto> activePlans = allPlans.stream()
                .filter(SubscriptionPlan::isActive)
                .map(PlanDto::from)
                .toList();

        List<SubscriptionPayment> rawPayments = paymentRepository
                .findAllByInstitutionIdOrderByPaidAtDescCreatedAtDesc(institutionId);

        BigDecimal totalPaid = rawPayments.stream()
                .filter(p -> p.getPaymentStatus() == SubscriptionPayment.PaymentStatus.COMPLETED)
                .map(SubscriptionPayment::getAmountUgx)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<SubscriptionPaymentDto> paymentDtos = rawPayments.stream()
                .map(p -> toDto(p, school, plansById.get(p.getSubscriptionPlanId())))
                .toList();

        return new SchoolBillingOverviewDto(
                school.getId(),
                school.getInstitutionCode(),
                school.getInstitutionName(),
                currentSub,
                entitlements,
                activePlans,
                totalPaid,
                "UGX",
                paymentDtos
        );
    }

    @Transactional
    public SubscriptionCheckoutResultDto checkoutSubscription(
            StarPrincipal principal,
            SubscriptionCheckoutRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));

        String normalizedKey = request.idempotencyKey() != null ? request.idempotencyKey().trim() : "";
        if (normalizedKey.isEmpty()) {
            throw new BusinessValidationException("IDEMPOTENCY_KEY_REQUIRED", "An idempotency key is required to prevent duplicate subscription charges");
        }

        SubscriptionPlan plan = planRepository.findByPlanCodeIgnoreCase(request.planCode().trim())
                .orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND", "Subscription plan not found: " + request.planCode()));

        if (!plan.isActive()) {
            throw new BusinessValidationException("PLAN_INACTIVE", "Selected subscription plan is no longer active");
        }
        if (plan.getPriceAmount() == null || plan.getPriceAmount().compareTo(BigDecimal.ZERO) <= 0
                || plan.getBillingInterval() == SubscriptionPlan.BillingInterval.FREE) {
            throw new BusinessValidationException("PAID_PLAN_REQUIRED", "Please select a paid UGX subscription plan for checkout");
        }

        // 1. Idempotency replay protection
        Optional<SubscriptionPayment> existingOpt = paymentRepository.findByIdempotencyKey(normalizedKey);
        if (existingOpt.isPresent()) {
            SubscriptionPayment existing = existingOpt.get();
            if (!institutionId.equals(existing.getInstitutionId())
                    || !plan.getId().equals(existing.getSubscriptionPlanId())) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_CONFLICT",
                        "This idempotency key was already used for a different subscription checkout"
                );
            }
            Subscription currentSub = existing.getSubscriptionId() != null
                    ? subscriptionRepository.findById(existing.getSubscriptionId()).orElse(null)
                    : subscriptionRepository.findLatestByInstitutionId(institutionId).orElse(null);
            Instant now = Instant.now();
            return new SubscriptionCheckoutResultDto(
                    toDto(existing, school, plan),
                    currentSub != null ? SubscriptionDto.from(currentSub, now) : null,
                    true
            );
        }

        int periods = request.billingPeriods() != null && request.billingPeriods() > 0 ? request.billingPeriods() : 1;
        int daysPerPeriod = durationDaysFor(plan);
        int totalDays = daysPerPeriod * periods;
        BigDecimal totalAmount = plan.getPriceAmount().multiply(BigDecimal.valueOf(periods));

        // 2. Activate or extend the school's subscription
        Instant now = Instant.now();
        Optional<Subscription> latestOpt = subscriptionRepository.findLatestByInstitutionId(institutionId);
        Subscription savedSub;
        UUID previousPlanId = null;

        if (latestOpt.isPresent()) {
            Subscription sub = latestOpt.get();
            previousPlanId = sub.getPlan() != null ? sub.getPlan().getId() : null;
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

        SubscriptionHistory history = new SubscriptionHistory();
        history.setSubscriptionId(savedSub.getId());
        history.setInstitutionId(institutionId);
        history.setPreviousPlanId(previousPlanId);
        history.setNewPlanId(plan.getId());
        history.setChangeReason("Self-service subscription checkout (" + plan.getPlanCode() + ", " + periods + "x " + plan.getBillingInterval().name() + ")");
        history.setChangedBy(principal.userId());
        historyRepository.save(history);

        // 3. Record subscription payment with unique receipt number
        long seq = paymentRepository.count() + 1;
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String receiptNumber = String.format("SP-SUB-%d-%05d-%s", Year.now().getValue(), seq, suffix);
        String providerRef = StringUtils.hasText(request.providerReference())
                ? request.providerReference().trim()
                : "LOCAL-" + request.paymentMethod().name() + "-" + suffix;

        SubscriptionPayment payment = new SubscriptionPayment();
        payment.setInstitutionId(institutionId);
        payment.setSubscriptionId(savedSub.getId());
        payment.setSubscriptionPlanId(plan.getId());
        payment.setAmountUgx(totalAmount);
        payment.setCurrencyCode(StringUtils.hasText(plan.getCurrencyCode()) ? plan.getCurrencyCode().trim() : "UGX");
        payment.setPaymentMethod(request.paymentMethod());
        payment.setPayerPhone(StringUtils.hasText(request.payerPhone()) ? request.payerPhone().trim() : null);
        payment.setPaymentStatus(SubscriptionPayment.PaymentStatus.COMPLETED);
        payment.setProviderReference(providerRef);
        payment.setIdempotencyKey(normalizedKey);
        payment.setReceiptNumber(receiptNumber);
        payment.setPaidBy(principal.userId());
        payment.setNotes(StringUtils.hasText(request.notes()) ? request.notes().trim() : null);
        payment.setPaidAt(now);

        SubscriptionPayment savedPayment = paymentRepository.save(payment);

        if (auditService != null) {
            auditService.record(
                    institutionId,
                    principal.userId(),
                    "SUBSCRIPTION_PAYMENT_COMPLETED",
                    "SubscriptionPayment",
                    savedPayment.getId(),
                    AuditLog.AuditLevel.SUCCESS,
                    "School paid STAR PLATFORM subscription " + plan.getPlanCode() + " (" + totalAmount + " UGX)",
                    null,
                    Map.of(
                            "receiptNumber", receiptNumber,
                            "planCode", plan.getPlanCode(),
                            "amountUgx", totalAmount.toPlainString(),
                            "paymentMethod", request.paymentMethod().name(),
                            "endsAt", String.valueOf(savedSub.getEndsAt())
                    )
            );
        }

        return new SubscriptionCheckoutResultDto(
                toDto(savedPayment, school, plan),
                SubscriptionDto.from(savedSub, now),
                false
        );
    }

    @Transactional(readOnly = true)
    public GeneratedSubscriptionReceipt generateReceiptPdf(StarPrincipal principal, UUID paymentId) {
        SubscriptionPayment payment;
        if (principal.superAdmin()) {
            payment = paymentRepository.findById(paymentId)
                    .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_PAYMENT_NOT_FOUND", "Subscription payment receipt not found"));
        } else {
            UUID institutionId = TenantGuard.requireInstitutionId(principal);
            payment = paymentRepository.findByIdAndInstitutionId(paymentId, institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_PAYMENT_NOT_FOUND", "Subscription payment receipt not found in your school"));
        }

        Institution school = institutionRepository.findById(payment.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));
        SubscriptionPlan plan = planRepository.findById(payment.getSubscriptionPlanId()).orElse(null);
        Subscription sub = payment.getSubscriptionId() != null
                ? subscriptionRepository.findById(payment.getSubscriptionId()).orElse(null)
                : null;

        byte[] pdf = pdfGenerator.generatePdf(new SubscriptionReceiptPdfGenerator.SubscriptionReceiptData(
                payment.getReceiptNumber(),
                school.getInstitutionName(),
                school.getInstitutionCode(),
                plan != null ? plan.getPlanName() : "STAR Subscription",
                plan != null ? plan.getPlanCode() : "-",
                plan != null ? plan.getBillingInterval().name() : "TERM",
                payment.getAmountUgx(),
                payment.getCurrencyCode(),
                payment.getPaymentMethod().name(),
                payment.getPayerPhone(),
                payment.getProviderReference(),
                payment.getPaymentStatus().name(),
                payment.getPaidAt(),
                sub != null ? sub.getEndsAt() : null
        ));

        String safeReceipt = payment.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_");
        return new GeneratedSubscriptionReceipt(pdf, "star-subscription-receipt-" + safeReceipt + ".pdf");
    }

    @Transactional(readOnly = true)
    public SuperAdminSubscriptionRevenueDto getSuperAdminSubscriptionRevenue(StarPrincipal principal) {
        if (principal == null || !principal.superAdmin()) {
            throw new ForbiddenException("Super Admin privileges are required to view platform subscription revenue");
        }

        List<SubscriptionPayment> allPayments = paymentRepository.findAllByOrderByPaidAtDescCreatedAtDesc();
        Map<UUID, Institution> schoolsById = institutionRepository.findAll().stream()
                .collect(Collectors.toMap(Institution::getId, Function.identity(), (a, b) -> a));
        Map<UUID, SubscriptionPlan> plansById = planRepository.findAll().stream()
                .collect(Collectors.toMap(SubscriptionPlan::getId, Function.identity(), (a, b) -> a));

        BigDecimal totalRevenue = allPayments.stream()
                .filter(p -> p.getPaymentStatus() == SubscriptionPayment.PaymentStatus.COMPLETED)
                .map(SubscriptionPayment::getAmountUgx)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long payingSchools = allPayments.stream()
                .filter(p -> p.getPaymentStatus() == SubscriptionPayment.PaymentStatus.COMPLETED)
                .map(SubscriptionPayment::getInstitutionId)
                .distinct()
                .count();

        List<SubscriptionPaymentDto> dtos = allPayments.stream()
                .map(p -> toDto(p, schoolsById.get(p.getInstitutionId()), plansById.get(p.getSubscriptionPlanId())))
                .toList();

        return new SuperAdminSubscriptionRevenueDto(
                totalRevenue,
                allPayments.size(),
                payingSchools,
                "UGX",
                dtos
        );
    }

    private SubscriptionPaymentDto toDto(SubscriptionPayment p, Institution school, SubscriptionPlan plan) {
        return new SubscriptionPaymentDto(
                p.getId(),
                p.getInstitutionId(),
                school != null ? school.getInstitutionCode() : "-",
                school != null ? school.getInstitutionName() : "Registered School",
                p.getSubscriptionId(),
                p.getSubscriptionPlanId(),
                plan != null ? plan.getPlanCode() : "-",
                plan != null ? plan.getPlanName() : "Subscription Plan",
                plan != null ? plan.getBillingInterval().name() : "-",
                p.getAmountUgx(),
                StringUtils.hasText(p.getCurrencyCode()) ? p.getCurrencyCode().trim() : "UGX",
                p.getPaymentMethod().name(),
                p.getPayerPhone(),
                p.getPaymentStatus().name(),
                p.getProviderReference(),
                p.getReceiptNumber(),
                p.getNotes(),
                p.getPaidAt(),
                p.getCreatedAt()
        );
    }

    private int durationDaysFor(SubscriptionPlan plan) {
        return switch (plan.getBillingInterval()) {
            case MONTHLY -> 30;
            case TERMLY -> 120;
            case YEARLY -> 365;
            case FREE -> 0;
        };
    }
}
