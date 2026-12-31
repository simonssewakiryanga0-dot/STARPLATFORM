package com.starplatform.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Authenticated REST API client for the STAR PLATFORM JavaFX Desktop Application.
 * Communicates strictly with the centralized Spring Boot backend (/api/v1) —
 * NEVER connects directly to PostgreSQL.
 */
public class StarApiClient {

    private final String baseUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private volatile String accessToken;

    public StarApiClient(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public JsonNode login(String identifier, String password) throws IOException, InterruptedException {
        String payload = objectMapper.writeValueAsString(Map.of(
                "identifier", identifier,
                "password", password,
                "clientType", "DESKTOP",
                "deviceName", "STAR Desktop JavaFX (" + System.getProperty("os.name") + ")"
        ));

        JsonNode root = post("/auth/login", payload, false);
        JsonNode data = root.path("data");
        this.accessToken = data.path("accessToken").asText(null);
        return data;
    }

    public JsonNode getHealth() throws IOException, InterruptedException {
        return get("/health", false).path("data");
    }

    // ------------------------------------------------------------------------
    // Super Admin Endpoints
    // ------------------------------------------------------------------------

    public JsonNode getSuperAdminDashboard() throws IOException, InterruptedException {
        return get("/super-admin/dashboard", true).path("data");
    }

    public JsonNode listInstitutions(String search, int size) throws IOException, InterruptedException {
        StringBuilder path = new StringBuilder("/super-admin/institutions?size=").append(size);
        if (search != null && !search.isBlank()) {
            path.append("&search=").append(URLEncoder.encode(search.trim(), StandardCharsets.UTF_8));
        }
        return get(path.toString(), true).path("data");
    }

    public JsonNode createInstitution(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/super-admin/institutions", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public record PdfDocument(byte[] bytes, String filename) {
    }

    public static String resolvePrimaryRole(JsonNode userNode) {
        if (userNode == null || userNode.isMissingNode() || userNode.isNull()) {
            return "STUDENT";
        }
        if (userNode.path("superAdmin").asBoolean(false)) {
            return "SUPER_ADMIN";
        }
        JsonNode rolesNode = userNode.path("roles");
        boolean hasSchoolAdmin = false;
        boolean hasTeacher = false;
        boolean hasAccountant = false;
        boolean hasParent = false;
        if (rolesNode.isArray()) {
            for (JsonNode r : rolesNode) {
                String role = r.asText("").trim().toUpperCase(java.util.Locale.ROOT);
                if ("SUPER_ADMIN".equals(role) || "ROLE_SUPER_ADMIN".equals(role)) {
                    return "SUPER_ADMIN";
                }
                if ("SCHOOL_ADMIN".equals(role) || "ROLE_SCHOOL_ADMIN".equals(role)) {
                    hasSchoolAdmin = true;
                } else if ("TEACHER".equals(role) || "LECTURER".equals(role) || "INSTRUCTOR".equals(role)
                        || "ROLE_TEACHER".equals(role) || "ROLE_LECTURER".equals(role) || "ROLE_INSTRUCTOR".equals(role)) {
                    hasTeacher = true;
                } else if ("ACCOUNTANT".equals(role) || "ROLE_ACCOUNTANT".equals(role)) {
                    hasAccountant = true;
                } else if ("PARENT".equals(role) || "ROLE_PARENT".equals(role)
                        || "GUARDIAN".equals(role) || "ROLE_GUARDIAN".equals(role)) {
                    hasParent = true;
                }
            }
        }
        if (hasSchoolAdmin) return "SCHOOL_ADMIN";
        if (hasTeacher) return "TEACHER";
        if (hasAccountant) return "ACCOUNTANT";
        if (hasParent) return "PARENT";
        return "STUDENT";
    }

    public JsonNode suspendInstitution(String institutionId, String reason) throws IOException, InterruptedException {
        String body = objectMapper.writeValueAsString(Map.of("reason", reason));
        return patch("/super-admin/institutions/" + institutionId + "/suspend", body, true).path("data");
    }

    public JsonNode activateInstitution(String institutionId) throws IOException, InterruptedException {
        return patch("/super-admin/institutions/" + institutionId + "/activate", "{}", true).path("data");
    }

    public JsonNode listSubscriptionPlans() throws IOException, InterruptedException {
        return get("/subscription/plans", true).path("data");
    }

    public JsonNode listAuditLogs(int size) throws IOException, InterruptedException {
        return get("/super-admin/audit-logs?size=" + size, true).path("data");
    }

    public JsonNode listSupportTickets() throws IOException, InterruptedException {
        return get("/support/tickets", true).path("data");
    }

    public JsonNode updateSupportTicketStatus(String ticketId, String status, String resolutionNotes) throws IOException, InterruptedException {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("status", status);
        if (resolutionNotes != null && !resolutionNotes.isBlank()) {
            payload.put("resolutionNotes", resolutionNotes.trim());
        }
        return patch("/support/tickets/" + ticketId + "/status", objectMapper.writeValueAsString(payload), true).path("data");
    }

    // ------------------------------------------------------------------------
    // School Admin / Institutional Endpoints (Strictly Tenant-Scoped)
    // ------------------------------------------------------------------------

    public JsonNode getSchoolDashboard() throws IOException, InterruptedException {
        return get("/school/dashboard", true).path("data");
    }

    public JsonNode listStudents(String search, int size) throws IOException, InterruptedException {
        StringBuilder path = new StringBuilder("/students?size=").append(size);
        if (search != null && !search.isBlank()) {
            path.append("&search=").append(URLEncoder.encode(search.trim(), StandardCharsets.UTF_8));
        }
        return get(path.toString(), true).path("data");
    }

    public JsonNode createStudent(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/students", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode listTeachers(String search, int size) throws IOException, InterruptedException {
        StringBuilder path = new StringBuilder("/teachers?size=").append(size);
        if (search != null && !search.isBlank()) {
            path.append("&search=").append(URLEncoder.encode(search.trim(), StandardCharsets.UTF_8));
        }
        return get(path.toString(), true).path("data");
    }

    public JsonNode createTeacher(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/teachers", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode listAcademicUnits() throws IOException, InterruptedException {
        return get("/academic-units", true).path("data");
    }

    public JsonNode createAcademicUnit(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/academic-units", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode listSubjects() throws IOException, InterruptedException {
        return get("/subjects", true).path("data");
    }

    public JsonNode createSubject(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/subjects", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode getFinanceSummary() throws IOException, InterruptedException {
        return get("/finance/summary", true).path("data");
    }

    public JsonNode listLibraryResources() throws IOException, InterruptedException {
        return get("/library/resources", true).path("data");
    }

    public JsonNode listNotifications() throws IOException, InterruptedException {
        return get("/notifications", true).path("data");
    }

    public JsonNode createAnnouncement(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/notifications/announcements", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode createSupportTicket(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/support/tickets", objectMapper.writeValueAsString(payload), true).path("data");
    }

    // ------------------------------------------------------------------------
    // User-to-Super-Admin Feedback Endpoints
    // ------------------------------------------------------------------------

    public JsonNode submitFeedback(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/feedback", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode listMyFeedback() throws IOException, InterruptedException {
        return get("/feedback/mine", true).path("data");
    }

    public JsonNode listAllFeedback() throws IOException, InterruptedException {
        return get("/feedback", true).path("data");
    }

    public JsonNode getFeedbackSummary() throws IOException, InterruptedException {
        return get("/feedback/summary", true).path("data");
    }

    public JsonNode respondToFeedback(String feedbackId, String status, String superAdminReply) throws IOException, InterruptedException {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("status", status);
        if (superAdminReply != null && !superAdminReply.isBlank()) {
            payload.put("superAdminReply", superAdminReply.trim());
        }
        return patch("/feedback/" + feedbackId + "/respond", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode updateSchoolBranding(Map<String, Object> payload) throws IOException, InterruptedException {
        return patch("/institutions/current/branding", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public PdfDocument downloadStudentReportCardPdf(String studentId) throws IOException, InterruptedException {
        return getPdf("/reports/students/" + studentId + "/pdf", "report-card-" + studentId + ".pdf");
    }

    // ------------------------------------------------------------------------
    // Portal Account Provisioning (School Admin)
    // ------------------------------------------------------------------------

    public JsonNode getTeacherPortalAccount(String teacherId) throws IOException, InterruptedException {
        return get("/teachers/" + teacherId + "/portal-account", true).path("data");
    }

    public JsonNode provisionTeacherPortalAccount(String teacherId, Map<String, Object> payload) throws IOException, InterruptedException {
        String json = payload == null ? "{}" : objectMapper.writeValueAsString(payload);
        return post("/teachers/" + teacherId + "/portal-account", json, true).path("data");
    }

    public JsonNode resetTeacherPortalPassword(String teacherId, Map<String, Object> payload) throws IOException, InterruptedException {
        String json = payload == null ? "{}" : objectMapper.writeValueAsString(payload);
        return post("/teachers/" + teacherId + "/portal-account/reset-password", json, true).path("data");
    }

    public JsonNode updateTeacherPortalAccountStatus(String teacherId, String status) throws IOException, InterruptedException {
        return patch("/teachers/" + teacherId + "/portal-account/status",
                objectMapper.writeValueAsString(Map.of("status", status)), true).path("data");
    }

    public JsonNode getStudentPortalAccount(String studentId) throws IOException, InterruptedException {
        return get("/students/" + studentId + "/portal-account", true).path("data");
    }

    public JsonNode provisionStudentPortalAccount(String studentId, Map<String, Object> payload) throws IOException, InterruptedException {
        String json = payload == null ? "{}" : objectMapper.writeValueAsString(payload);
        return post("/students/" + studentId + "/portal-account", json, true).path("data");
    }

    public JsonNode resetStudentPortalPassword(String studentId, Map<String, Object> payload) throws IOException, InterruptedException {
        String json = payload == null ? "{}" : objectMapper.writeValueAsString(payload);
        return post("/students/" + studentId + "/portal-account/reset-password", json, true).path("data");
    }

    public JsonNode updateStudentPortalAccountStatus(String studentId, String status) throws IOException, InterruptedException {
        return patch("/students/" + studentId + "/portal-account/status",
                objectMapper.writeValueAsString(Map.of("status", status)), true).path("data");
    }

    // ------------------------------------------------------------------------
    // Live Teacher Portal (Strictly JWT-Scoped /api/v1/portal/teacher/me)
    // ------------------------------------------------------------------------

    public JsonNode getTeacherPortalOverview() throws IOException, InterruptedException {
        return get("/portal/teacher/me", true).path("data");
    }

    public JsonNode createTeacherAttendanceSession(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/portal/teacher/me/attendance/sessions", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode submitTeacherAttendanceRecords(String sessionId, Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/portal/teacher/me/attendance/sessions/" + sessionId + "/records",
                objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode getTeacherAttendanceSessionSummary(String sessionId) throws IOException, InterruptedException {
        return get("/portal/teacher/me/attendance/sessions/" + sessionId, true).path("data");
    }

    public JsonNode enterTeacherMarks(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/portal/teacher/me/marks", objectMapper.writeValueAsString(payload), true).path("data");
    }

    // ------------------------------------------------------------------------
    // Live Student Portal (Strictly JWT-Scoped /api/v1/portal/student/me)
    // ------------------------------------------------------------------------

    public JsonNode getStudentPortalOverview() throws IOException, InterruptedException {
        return get("/portal/student/me", true).path("data");
    }

    public PdfDocument downloadOwnReportCardPdf(String enrollmentId, String academicPeriodId) throws IOException, InterruptedException {
        StringBuilder path = new StringBuilder("/portal/student/me/report-card/pdf");
        boolean hasQuery = false;
        if (enrollmentId != null && !enrollmentId.isBlank()) {
            path.append("?enrollmentId=").append(URLEncoder.encode(enrollmentId.trim(), StandardCharsets.UTF_8));
            hasQuery = true;
        }
        if (academicPeriodId != null && !academicPeriodId.isBlank()) {
            path.append(hasQuery ? "&" : "?")
                    .append("academicPeriodId=").append(URLEncoder.encode(academicPeriodId.trim(), StandardCharsets.UTF_8));
        }
        return getPdf(path.toString(), "star-report-card.pdf");
    }

    public PdfDocument downloadOwnPaymentReceiptPdf(String paymentId) throws IOException, InterruptedException {
        return getPdf("/portal/student/me/finance/payments/" + paymentId + "/receipt/pdf",
                "star-receipt-" + paymentId + ".pdf");
    }

    public JsonNode submitStudentPayment(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/portal/student/me/payments", objectMapper.writeValueAsString(payload), true).path("data");
    }

    // ─── School Subscription Billing (/api/v1/billing/subscription/*) ─────────

    public JsonNode getSchoolBillingOverview() throws IOException, InterruptedException {
        return get("/billing/subscription/me", true).path("data");
    }

    public JsonNode checkoutSubscription(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/billing/subscription/checkout", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public PdfDocument downloadSubscriptionReceiptPdf(String paymentId) throws IOException, InterruptedException {
        return getPdf("/billing/subscription/payments/" + paymentId + "/receipt/pdf",
                "star-subscription-receipt-" + paymentId + ".pdf");
    }

    // ─── Super Admin Payment Oversight & Subscription Revenue ─────────────────

    public JsonNode getSuperAdminSubscriptionRevenue() throws IOException, InterruptedException {
        return get("/super-admin/payments/subscriptions", true).path("data");
    }

    public PdfDocument downloadSuperAdminSubscriptionReceiptPdf(String paymentId) throws IOException, InterruptedException {
        return getPdf("/super-admin/payments/subscriptions/" + paymentId + "/receipt/pdf",
                "star-subscription-receipt-" + paymentId + ".pdf");
    }

    public JsonNode getSuperAdminPaymentSummary() throws IOException, InterruptedException {
        return get("/super-admin/payments/summary", true).path("data");
    }

    public JsonNode listSuperAdminSchoolPayments(String institutionId) throws IOException, InterruptedException {
        return get("/super-admin/payments/schools/" + institutionId, true).path("data");
    }

    public PdfDocument downloadSuperAdminSchoolReceiptPdf(String institutionId, String paymentId) throws IOException, InterruptedException {
        return getPdf("/super-admin/payments/schools/" + institutionId + "/" + paymentId + "/receipt/pdf",
                "fee-receipt-" + paymentId + ".pdf");
    }

    // ─── Option C: Flutterwave v3 / Sandbox Payment Gateway & Subaccounts ─────

    public JsonNode getPaymentGatewayConfig() throws IOException, InterruptedException {
        return get("/payments/gateway/config", true).path("data");
    }

    public JsonNode initiateGatewayPayment(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/payments/gateway/initiate", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode verifyGatewayPayment(String intentId) throws IOException, InterruptedException {
        return post("/payments/gateway/intents/" + intentId + "/verify", "{}", true).path("data");
    }

    public JsonNode confirmSandboxGatewayPayment(String intentId) throws IOException, InterruptedException {
        return post("/payments/gateway/intents/" + intentId + "/sandbox-confirm", "{}", true).path("data");
    }

    public JsonNode getSchoolPayoutConfig(String institutionId) throws IOException, InterruptedException {
        return get("/super-admin/payments/schools/" + institutionId + "/payout-config", true).path("data");
    }

    public JsonNode updateSchoolPayoutConfig(String institutionId, Map<String, Object> payload) throws IOException, InterruptedException {
        return patch("/super-admin/payments/schools/" + institutionId + "/payout-config",
                objectMapper.writeValueAsString(payload), true).path("data");
    }

    // ─── Parent Self-Service Portal (/api/v1/portal/parent/me) ────────────────

    public JsonNode getParentPortalOverview() throws IOException, InterruptedException {
        return get("/portal/parent/me", true).path("data");
    }

    public PdfDocument downloadParentReportCardPdf(String studentId) throws IOException, InterruptedException {
        return getPdf("/portal/parent/me/children/" + studentId + "/report-card/pdf",
                "star-report-card-" + studentId + ".pdf");
    }

    public PdfDocument downloadParentPaymentReceiptPdf(String paymentId) throws IOException, InterruptedException {
        return getPdf("/portal/parent/me/finance/payments/" + paymentId + "/receipt/pdf",
                "star-receipt-" + paymentId + ".pdf");
    }

    public void changeOwnPassword(String currentPassword, String newPassword) throws IOException, InterruptedException {
        String body = objectMapper.writeValueAsString(Map.of(
                "currentPassword", currentPassword,
                "newPassword", newPassword
        ));
        post("/auth/change-password", body, true);
    }

    public void logout() {
        try {
            if (accessToken != null) {
                post("/auth/logout", "{}", true);
            }
        } catch (Exception ignored) {
            // Best-effort server logout before clearing desktop session
        } finally {
            this.accessToken = null;
        }
    }

    public boolean isAuthenticated() {
        return accessToken != null && !accessToken.isBlank();
    }

    private JsonNode get(String path, boolean authenticated) throws IOException, InterruptedException {
        HttpRequest.Builder builder = baseRequest(path, authenticated).GET();
        return send(builder.build());
    }

    private JsonNode post(String path, String jsonBody, boolean authenticated) throws IOException, InterruptedException {
        HttpRequest.Builder builder = baseRequest(path, authenticated)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        return send(builder.build());
    }

    private JsonNode patch(String path, String jsonBody, boolean authenticated) throws IOException, InterruptedException {
        HttpRequest.Builder builder = baseRequest(path, authenticated)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody));
        return send(builder.build());
    }

    private HttpRequest.Builder baseRequest(String path, boolean authenticated) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("X-Request-ID", UUID.randomUUID().toString());
        if (authenticated && accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        return builder;
    }

    private PdfDocument getPdf(String path, String fallbackFilename) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(25))
                .header("Accept", "application/pdf, application/json")
                .header("X-Request-ID", UUID.randomUUID().toString())
                .GET();
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }

        HttpResponse<byte[]> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        byte[] body = response.body() == null ? new byte[0] : response.body();
        if (response.statusCode() >= 400) {
            String message = "PDF download failed (" + response.statusCode() + ")";
            try {
                String text = new String(body, StandardCharsets.UTF_8);
                if (!text.isBlank()) {
                    JsonNode root = objectMapper.readTree(text);
                    message = root.path("message").asText(message);
                }
            } catch (Exception ignored) {
                // Keep HTTP status message
            }
            throw new IOException(message);
        }

        String filename = extractFilename(response.headers().firstValue("Content-Disposition").orElse(""), fallbackFilename);
        return new PdfDocument(body, filename);
    }

    private static String extractFilename(String contentDisposition, String fallback) {
        if (contentDisposition == null || contentDisposition.isBlank()) {
            return fallback;
        }
        int idx = contentDisposition.indexOf("filename=");
        if (idx < 0) {
            return fallback;
        }
        String raw = contentDisposition.substring(idx + "filename=".length()).trim();
        if (raw.startsWith("\"")) {
            int end = raw.indexOf('"', 1);
            if (end > 1) {
                raw = raw.substring(1, end);
            }
        } else {
            int semi = raw.indexOf(';');
            if (semi > 0) {
                raw = raw.substring(0, semi).trim();
            }
        }
        return raw.isBlank() ? fallback : raw;
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        String body = response.body() == null ? "" : response.body();
        JsonNode root = body.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(body);
        if (response.statusCode() >= 400) {
            String message = root.path("message").asText("API request failed (" + response.statusCode() + ")");
            throw new IOException(message);
        }
        return root;
    }
}
