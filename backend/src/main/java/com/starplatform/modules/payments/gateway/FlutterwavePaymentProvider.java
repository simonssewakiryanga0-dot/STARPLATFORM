package com.starplatform.modules.payments.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.modules.payments.config.PaymentGatewayProperties;
import com.starplatform.modules.payments.entity.GatewayPaymentIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Production Flutterwave v3 Uganda Payment Gateway implementation.
 * Supports:
 * - Standard Hosted Checkout (/v3/payments) for MTN MoMo Uganda, Airtel Money Uganda,
 *   Visa/Mastercard, and Bank Transfer in UGX.
 * - Multi-School Split Settlement (`subaccounts`) for student/parent fee payments while
 *   STAR PLATFORM subscription payments settle 100% into the main platform merchant account.
 * - Constant-time `verif-hash` webhook signature verification (`MessageDigest.isEqual`).
 * - Mandatory server-to-server transaction re-verification (/v3/transactions/{id}/verify).
 */
@Component
public class FlutterwavePaymentProvider implements PaymentGatewayProvider {

    private static final Logger log = LoggerFactory.getLogger(FlutterwavePaymentProvider.class);

    private final PaymentGatewayProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public FlutterwavePaymentProvider(PaymentGatewayProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(3000, properties.getFlutterwave().getConnectTimeoutMs())))
                .build();
    }

    @Override
    public GatewayPaymentIntent.GatewayProvider providerType() {
        return GatewayPaymentIntent.GatewayProvider.FLUTTERWAVE;
    }

    @Override
    public InitiationResult initiate(InitiationCommand cmd) {
        PaymentGatewayProperties.Flutterwave flw = properties.getFlutterwave();
        if (!flw.isConfigured()) {
            return new InitiationResult(
                    false, null, null, null, null,
                    "Flutterwave is not configured: set FLW_SECRET_KEY in environment variables."
            );
        }

        try {
            Map<String, Object> body = buildStandardCheckoutPayload(cmd, flw.getRedirectUrl());
            String json = objectMapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimTrailingSlash(flw.getBaseUrl()) + "/payments"))
                    .timeout(Duration.ofMillis(Math.max(5000, flw.getReadTimeoutMs())))
                    .header("Authorization", "Bearer " + flw.getSecretKey().trim())
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            String flwStatus = root.path("status").asText("");
            String link = root.path("data").path("link").asText("");

            if (response.statusCode() >= 200 && response.statusCode() < 300
                    && "success".equalsIgnoreCase(flwStatus) && StringUtils.hasText(link)) {
                return new InitiationResult(
                        true,
                        link,
                        null,
                        null,
                        "Complete payment on Flutterwave checkout (MTN MoMo, Airtel Money, Card, or Bank Transfer).",
                        null
                );
            }

            String message = root.path("message").asText("Flutterwave checkout initialization failed (HTTP " + response.statusCode() + ")");
            log.warn("Flutterwave /payments rejected txRef={}: status={} message={}", cmd.txRef(), response.statusCode(), message);
            return new InitiationResult(false, null, null, null, null, message);
        } catch (Exception ex) {
            log.error("Flutterwave /payments error for txRef={}: {}", cmd.txRef(), ex.getMessage());
            return new InitiationResult(false, null, null, null, null, "Unable to reach Flutterwave payment gateway: " + ex.getMessage());
        }
    }

    /**
     * Builds the Flutterwave v3 Standard Payment payload, attaching `subaccounts`
     * ONLY when a school subaccount ID is provided (fee collections).
     */
    public Map<String, Object> buildStandardCheckoutPayload(InitiationCommand cmd, String redirectUrl) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tx_ref", cmd.txRef());
        payload.put("amount", cmd.amountUgx().stripTrailingZeros().toPlainString());
        payload.put("currency", StringUtils.hasText(cmd.currencyCode()) ? cmd.currencyCode().trim().toUpperCase() : "UGX");
        payload.put("redirect_url", StringUtils.hasText(redirectUrl) ? redirectUrl : "http://localhost:5500");
        payload.put("payment_options", resolvePaymentOptions(cmd.paymentMethod()));

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("email", StringUtils.hasText(cmd.customerEmail()) ? cmd.customerEmail() : "payments@starplatform.ug");
        if (StringUtils.hasText(cmd.customerPhone())) {
            customer.put("phonenumber", cmd.customerPhone().trim());
        }
        customer.put("name", StringUtils.hasText(cmd.customerName()) ? cmd.customerName() : "STAR PLATFORM Payer");
        payload.put("customer", customer);

        Map<String, Object> customizations = new LinkedHashMap<>();
        customizations.put("title", StringUtils.hasText(cmd.title()) ? cmd.title() : "STAR PLATFORM Payment");
        customizations.put("description", StringUtils.hasText(cmd.description()) ? cmd.description() : "Official UGX Payment");
        payload.put("customizations", customizations);

        if (cmd.metadata() != null && !cmd.metadata().isEmpty()) {
            payload.put("meta", cmd.metadata());
        }

        // Multi-School Split Settlement: route student/parent fee payments directly to the school's subaccount
        if (StringUtils.hasText(cmd.subaccountId())) {
            Map<String, Object> subaccount = new LinkedHashMap<>();
            subaccount.put("id", cmd.subaccountId().trim());
            if (cmd.platformFeePercent() != null && cmd.platformFeePercent().compareTo(BigDecimal.ZERO) > 0) {
                subaccount.put("transaction_charge_type", "percentage");
                subaccount.put("transaction_charge", cmd.platformFeePercent());
            }
            payload.put("subaccounts", List.of(subaccount));
        }

        return payload;
    }

    @Override
    public VerificationResult verifyTransaction(String txRef, String providerTxId) {
        PaymentGatewayProperties.Flutterwave flw = properties.getFlutterwave();
        if (!flw.isConfigured()) {
            return new VerificationResult(
                    VerifiedStatus.FAILED, txRef, providerTxId, null, null, null,
                    "Flutterwave secret key is not configured"
            );
        }

        try {
            String url = StringUtils.hasText(providerTxId)
                    ? trimTrailingSlash(flw.getBaseUrl()) + "/transactions/" + URLEncoder.encode(providerTxId.trim(), StandardCharsets.UTF_8) + "/verify"
                    : trimTrailingSlash(flw.getBaseUrl()) + "/transactions/verify_by_reference?tx_ref=" + URLEncoder.encode(txRef, StandardCharsets.UTF_8);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(Math.max(5000, flw.getReadTimeoutMs())))
                    .header("Authorization", "Bearer " + flw.getSecretKey().trim())
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || !"success".equalsIgnoreCase(root.path("status").asText())) {
                return new VerificationResult(
                        VerifiedStatus.PENDING, txRef, providerTxId, null, null, null,
                        root.path("message").asText("Transaction verification returned HTTP " + response.statusCode())
                );
            }

            JsonNode data = root.path("data");
            String statusStr = data.path("status").asText("").trim().toLowerCase();
            String verifiedTxRef = data.path("tx_ref").asText(txRef);
            String verifiedId = data.path("id").asText(providerTxId);
            String flwRef = data.path("flw_ref").asText(null);
            BigDecimal amount = data.has("amount") && !data.path("amount").isNull()
                    ? new BigDecimal(data.path("amount").asText("0"))
                    : null;
            String currency = data.path("currency").asText(null);
            String processorMsg = data.path("processor_response").asText(null);

            VerifiedStatus mapped = switch (statusStr) {
                case "successful", "completed" -> VerifiedStatus.SUCCESSFUL;
                case "failed", "cancelled", "expired" -> VerifiedStatus.FAILED;
                default -> VerifiedStatus.PENDING;
            };

            return new VerificationResult(mapped, verifiedTxRef, verifiedId, flwRef, amount, currency, processorMsg);
        } catch (Exception ex) {
            log.error("Flutterwave verify error for txRef={}: {}", txRef, ex.getMessage());
            return new VerificationResult(VerifiedStatus.PENDING, txRef, providerTxId, null, null, null, ex.getMessage());
        }
    }

    @Override
    public boolean verifyWebhookSignature(String signatureHeader) {
        String expected = properties.getFlutterwave().getWebhookSecretHash();
        if (!StringUtils.hasText(expected) || !StringUtils.hasText(signatureHeader)) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.trim().getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    private String resolvePaymentOptions(String paymentMethod) {
        if (!StringUtils.hasText(paymentMethod)) {
            return "mobilemoneyuganda,card,banktransfer";
        }
        return switch (paymentMethod.trim().toUpperCase()) {
            case "MTN_MOMO", "AIRTEL_MONEY", "MOBILE_MONEY" -> "mobilemoneyuganda";
            case "CARD", "ONLINE" -> "card,mobilemoneyuganda";
            case "BANK_TRANSFER" -> "banktransfer,mobilemoneyuganda";
            default -> "mobilemoneyuganda,card,banktransfer";
        };
    }

    private String trimTrailingSlash(String url) {
        if (url == null) return "https://api.flutterwave.com/v3";
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
