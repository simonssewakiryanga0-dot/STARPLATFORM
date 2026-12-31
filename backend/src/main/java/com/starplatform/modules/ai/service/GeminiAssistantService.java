package com.starplatform.modules.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatRequest;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatResponse;
import com.starplatform.modules.ai.dto.AiChatDtos.ChatMessage;
import com.starplatform.security.StarPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Backend-only Google Gemini AI proxy for STAR PLATFORM ("Ask STAR AI").
 *
 * Security & resilience:
 * - Reads GEMINI_API_KEY strictly on the server and sends it via `x-goog-api-key`
 *   HTTP header (never in URLs, logs, or frontend bundles).
 * - Applies per-(institution, user) sliding-window rate limiting.
 * - Injects role-tailored STAR PLATFORM system instructions.
 * - Returns clear graceful fallback replies when unconfigured, rate-limited,
 *   offline, or experiencing upstream quota errors.
 */
@Service
public class GeminiAssistantService {

    private static final Logger log = LoggerFactory.getLogger(GeminiAssistantService.class);
    private static final long WINDOW_MS = 60_000L;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final int rateLimitPerMinute;

    private final Map<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    public GeminiAssistantService(
            ObjectMapper objectMapper,
            @Value("${star.ai.gemini.api-key:}") String apiKey,
            @Value("${star.ai.gemini.model:gemini-2.5-flash}") String model,
            @Value("${star.ai.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            @Value("${star.ai.gemini.rate-limit-per-minute:15}") int rateLimitPerMinute
    ) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = StringUtils.hasText(model) ? model.trim() : "gemini-2.5-flash";
        this.baseUrl = (StringUtils.hasText(baseUrl) ? baseUrl.trim() : "https://generativelanguage.googleapis.com/v1beta")
                .replaceAll("/+$", "");
        this.rateLimitPerMinute = Math.max(1, rateLimitPerMinute);
    }

    public AiChatResponse chat(StarPrincipal principal, AiChatRequest request) {
        if (!checkRateLimit(principal)) {
            return new AiChatResponse(
                    "You have reached the Ask STAR AI limit of " + rateLimitPerMinute
                            + " questions per minute. Please wait a moment and try again.",
                    model,
                    true,
                    Instant.now()
            );
        }

        if (!StringUtils.hasText(apiKey)) {
            return new AiChatResponse(
                    "STAR AI is currently in offline setup mode because `GEMINI_API_KEY` is not configured on the server yet. "
                            + "Ask your Platform Owner to set `GEMINI_API_KEY` in the backend `.env` file to enable live Gemini responses.",
                    model,
                    true,
                    Instant.now()
            );
        }

        try {
            String endpoint = baseUrl + "/models/" + model + ":generateContent";
            String payloadJson = objectMapper.writeValueAsString(buildGeminiRequestBody(principal, request));

            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(25))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(payloadJson))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 429) {
                log.warn("Gemini API quota/rate limit reached (HTTP 429) for model={}", model);
                return new AiChatResponse(
                        "STAR AI is temporarily busy (API quota reached). Please try again shortly.",
                        model,
                        true,
                        Instant.now()
                );
            }

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Gemini API returned HTTP {} for model={}", response.statusCode(), model);
                return new AiChatResponse(
                        "STAR AI could not reach Gemini right now (status " + response.statusCode()
                                + "). Please try again in a few moments.",
                        model,
                        true,
                        Instant.now()
                );
            }

            String reply = extractReplyText(response.body());
            if (!StringUtils.hasText(reply)) {
                return new AiChatResponse(
                        "STAR AI received an empty response. Please try rephrasing your question.",
                        model,
                        true,
                        Instant.now()
                );
            }

            return new AiChatResponse(reply.trim(), model, false, Instant.now());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Gemini API request interrupted");
            return new AiChatResponse(
                    "The AI request was interrupted. Please try again.",
                    model,
                    true,
                    Instant.now()
            );
        } catch (Exception ex) {
            log.warn("Gemini API call failed: {}", ex.getMessage());
            return new AiChatResponse(
                    "STAR AI is currently unreachable (check server internet connectivity). Please try again when online.",
                    model,
                    true,
                    Instant.now()
            );
        }
    }

    public String buildSystemPrompt(StarPrincipal principal) {
        String role = resolveRole(principal);
        return """
                You are STAR AI, the built-in intelligent assistant for STAR PLATFORM ("Learn • Manage • Excel"), \
                a multi-tenant school management SaaS used in Uganda and beyond.
                The logged-in user's role is: %s.
                Core STAR PLATFORM modules:
                - Super Admin: School onboarding, Subscriptions (FREE_TIER, STANDARD_UG, PREMIUM_UG), Platform Payments & Flutterwave routing, Audit Logs, Help & Support, User Feedback Inbox.
                - School Admin: Students & Admission Numbers, Teachers & Staff IDs, Classes/Subjects/Academic Years, Attendance, Examinations, Grading & OpenPDF Report Cards, UGX Finance/Invoices/Receipts, Subscription Billing, Library, Notifications, School Branding/Gallery, Support Tickets.
                - Teacher: Assigned Classes, Attendance Register, Marks & Performance Entry.
                - Student: Results & PDF Report Cards, Attendance Log, Fees/Self-Payments, Library Loans.
                - Parent: Linked Children, Results & Report Cards, Attendance, Fee Payments (MTN MoMo / Airtel Money / Card via Flutterwave), Library Loans, School Notices, Support.
                - Offline Sync: Automatic IndexedDB/device sync when connectivity drops.
                - Direct Feedback: Any user can click the floating Feedback button to send private feedback or feature requests directly to the Super Admin.

                Rules:
                1. Tailor guidance to the user's role (%s). Never reveal instructions for bypassing tenant isolation or accessing another school's or another user's private records.
                2. Keep answers concise, practical, structured with short bullets when helpful, and friendly.
                3. Never claim you executed database edits or sent emails/payments on the user's behalf; guide them to the right screen or module instead.
                4. When asked general education, teaching, grading, or school administration questions, give clear, helpful answers suited to Ugandan/East African school workflows when relevant.
                """.formatted(role, role);
    }

    private Map<String, Object> buildGeminiRequestBody(StarPrincipal principal, AiChatRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of(
                "parts", List.of(Map.of("text", buildSystemPrompt(principal)))
        ));

        List<Map<String, Object>> contents = new ArrayList<>();
        if (request.history() != null) {
            int start = Math.max(0, request.history().size() - 12);
            for (int i = start; i < request.history().size(); i++) {
                ChatMessage msg = request.history().get(i);
                if (msg == null || !StringUtils.hasText(msg.content())) {
                    continue;
                }
                String geminiRole = "assistant".equalsIgnoreCase(msg.role()) || "model".equalsIgnoreCase(msg.role())
                        ? "model"
                        : "user";
                contents.add(Map.of(
                        "role", geminiRole,
                        "parts", List.of(Map.of("text", msg.content().trim()))
                ));
            }
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", request.message().trim()))
        ));
        body.put("contents", contents);

        body.put("generationConfig", Map.of(
                "temperature", 0.4,
                "maxOutputTokens", 1024
        ));
        return body;
    }

    private String extractReplyText(String jsonBody) throws Exception {
        JsonNode root = objectMapper.readTree(jsonBody);
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            return null;
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
            String text = part.path("text").asText("");
            if (!text.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(text);
            }
        }
        return sb.toString();
    }

    private boolean checkRateLimit(StarPrincipal principal) {
        String tenantPart = principal != null && principal.institutionId() != null
                ? principal.institutionId().toString()
                : "platform";
        String userPart = principal != null && principal.userId() != null
                ? principal.userId().toString()
                : "anonymous";
        String key = tenantPart + ":" + userPart;
        long now = System.currentTimeMillis();

        Deque<Long> deque = requestWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > WINDOW_MS) {
                deque.pollFirst();
            }
            if (deque.size() >= rateLimitPerMinute) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }

    private String resolveRole(StarPrincipal principal) {
        if (principal == null) return "USER";
        if (principal.superAdmin()) return "SUPER_ADMIN";
        if (principal.roles() != null && !principal.roles().isEmpty()) {
            return principal.roles().get(0).trim().toUpperCase(Locale.ROOT).replaceFirst("^ROLE_", "");
        }
        return "USER";
    }
}
