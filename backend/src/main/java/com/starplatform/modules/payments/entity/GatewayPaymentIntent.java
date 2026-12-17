package com.starplatform.modules.payments.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Tracks every asynchronous external/sandbox gateway payment lifecycle
 * (PENDING -> COMPLETED / FAILED) for both School Subscriptions (Schools -> STAR PLATFORM)
 * and Student/Parent Fee Payments (Parents & Students -> School Subaccount).
 */
@Entity
@Table(name = "gateway_payment_intents")
public class GatewayPaymentIntent {

    public enum PaymentScope {
        STUDENT_FEE, SUBSCRIPTION
    }

    public enum PayerRole {
        SCHOOL_ADMIN, PARENT, STUDENT
    }

    public enum GatewayProvider {
        SANDBOX, FLUTTERWAVE
    }

    public enum IntentStatus {
        PENDING, COMPLETED, FAILED, CANCELLED, EXPIRED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "institution_id", nullable = false)
    private UUID institutionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_scope", nullable = false, length = 30)
    private PaymentScope paymentScope;

    @Column(name = "payer_user_id", nullable = false)
    private UUID payerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payer_role", nullable = false, length = 20)
    private PayerRole payerRole;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "subscription_plan_id")
    private UUID subscriptionPlanId;

    @Column(name = "billing_periods", nullable = false)
    private int billingPeriods = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 30)
    private GatewayProvider provider;

    @Column(name = "payment_method", nullable = false, length = 40)
    private String paymentMethod;

    @Column(name = "tx_ref", nullable = false, length = 120, unique = true)
    private String txRef;

    @Column(name = "idempotency_key", nullable = false, length = 128, unique = true)
    private String idempotencyKey;

    @Column(name = "amount_ugx", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountUgx;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private String currencyCode = "UGX";

    @Column(name = "payer_phone", length = 30)
    private String payerPhone;

    @Column(name = "payer_email", length = 255)
    private String payerEmail;

    @Column(name = "subaccount_id", length = 120)
    private String subaccountId;

    @Column(name = "platform_fee_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal platformFeePercent = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private IntentStatus status = IntentStatus.PENDING;

    @Column(name = "checkout_url", columnDefinition = "TEXT")
    private String checkoutUrl;

    @Column(name = "provider_tx_id", length = 120)
    private String providerTxId;

    @Column(name = "provider_flw_ref", length = 120)
    private String providerFlwRef;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "settled_student_payment_id")
    private UUID settledStudentPaymentId;

    @Column(name = "settled_subscription_payment_id")
    private UUID settledSubscriptionPaymentId;

    @Column(name = "webhook_verified_at")
    private Instant webhookVerifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public UUID getInstitutionId() { return institutionId; }
    public void setInstitutionId(UUID institutionId) { this.institutionId = institutionId; }
    public PaymentScope getPaymentScope() { return paymentScope; }
    public void setPaymentScope(PaymentScope paymentScope) { this.paymentScope = paymentScope; }
    public UUID getPayerUserId() { return payerUserId; }
    public void setPayerUserId(UUID payerUserId) { this.payerUserId = payerUserId; }
    public PayerRole getPayerRole() { return payerRole; }
    public void setPayerRole(PayerRole payerRole) { this.payerRole = payerRole; }
    public UUID getStudentId() { return studentId; }
    public void setStudentId(UUID studentId) { this.studentId = studentId; }
    public UUID getInvoiceId() { return invoiceId; }
    public void setInvoiceId(UUID invoiceId) { this.invoiceId = invoiceId; }
    public UUID getSubscriptionPlanId() { return subscriptionPlanId; }
    public void setSubscriptionPlanId(UUID subscriptionPlanId) { this.subscriptionPlanId = subscriptionPlanId; }
    public int getBillingPeriods() { return billingPeriods; }
    public void setBillingPeriods(int billingPeriods) { this.billingPeriods = billingPeriods; }
    public GatewayProvider getProvider() { return provider; }
    public void setProvider(GatewayProvider provider) { this.provider = provider; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getTxRef() { return txRef; }
    public void setTxRef(String txRef) { this.txRef = txRef; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public BigDecimal getAmountUgx() { return amountUgx; }
    public void setAmountUgx(BigDecimal amountUgx) { this.amountUgx = amountUgx; }
    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }
    public String getPayerPhone() { return payerPhone; }
    public void setPayerPhone(String payerPhone) { this.payerPhone = payerPhone; }
    public String getPayerEmail() { return payerEmail; }
    public void setPayerEmail(String payerEmail) { this.payerEmail = payerEmail; }
    public String getSubaccountId() { return subaccountId; }
    public void setSubaccountId(String subaccountId) { this.subaccountId = subaccountId; }
    public BigDecimal getPlatformFeePercent() { return platformFeePercent; }
    public void setPlatformFeePercent(BigDecimal platformFeePercent) { this.platformFeePercent = platformFeePercent; }
    public IntentStatus getStatus() { return status; }
    public void setStatus(IntentStatus status) { this.status = status; }
    public String getCheckoutUrl() { return checkoutUrl; }
    public void setCheckoutUrl(String checkoutUrl) { this.checkoutUrl = checkoutUrl; }
    public String getProviderTxId() { return providerTxId; }
    public void setProviderTxId(String providerTxId) { this.providerTxId = providerTxId; }
    public String getProviderFlwRef() { return providerFlwRef; }
    public void setProviderFlwRef(String providerFlwRef) { this.providerFlwRef = providerFlwRef; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public UUID getSettledStudentPaymentId() { return settledStudentPaymentId; }
    public void setSettledStudentPaymentId(UUID settledStudentPaymentId) { this.settledStudentPaymentId = settledStudentPaymentId; }
    public UUID getSettledSubscriptionPaymentId() { return settledSubscriptionPaymentId; }
    public void setSettledSubscriptionPaymentId(UUID settledSubscriptionPaymentId) { this.settledSubscriptionPaymentId = settledSubscriptionPaymentId; }
    public Instant getWebhookVerifiedAt() { return webhookVerifiedAt; }
    public void setWebhookVerifiedAt(Instant webhookVerifiedAt) { this.webhookVerifiedAt = webhookVerifiedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
