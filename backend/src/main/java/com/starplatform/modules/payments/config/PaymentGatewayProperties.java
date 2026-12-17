package com.starplatform.modules.payments.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for STAR PLATFORM Payment Gateway (Option C).
 * Supports SANDBOX (default for local dev/testing) and FLUTTERWAVE (live Uganda UGX
 * MTN MoMo, Airtel Money, Visa/Mastercard, Bank Transfer, and multi-school subaccounts).
 */
@Component
@ConfigurationProperties(prefix = "star.payments")
public class PaymentGatewayProperties {

    private String provider = "SANDBOX";
    private Flutterwave flutterwave = new Flutterwave();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public Flutterwave getFlutterwave() { return flutterwave; }
    public void setFlutterwave(Flutterwave flutterwave) { this.flutterwave = flutterwave; }

    public static class Flutterwave {
        private String baseUrl = "https://api.flutterwave.com/v3";
        private String secretKey = "";
        private String publicKey = "";
        private String webhookSecretHash = "";
        private String redirectUrl = "http://localhost:5500";
        private int connectTimeoutMs = 10000;
        private int readTimeoutMs = 20000;

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public String getPublicKey() { return publicKey; }
        public void setPublicKey(String publicKey) { this.publicKey = publicKey; }
        public String getWebhookSecretHash() { return webhookSecretHash; }
        public void setWebhookSecretHash(String webhookSecretHash) { this.webhookSecretHash = webhookSecretHash; }
        public String getRedirectUrl() { return redirectUrl; }
        public void setRedirectUrl(String redirectUrl) { this.redirectUrl = redirectUrl; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }

        public boolean isConfigured() {
            return secretKey != null && !secretKey.isBlank();
        }
    }
}
