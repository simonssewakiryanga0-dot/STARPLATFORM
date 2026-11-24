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

    public JsonNode suspendInstitution(String institutionId, String reason) throws IOException, InterruptedException {
        String body = objectMapper.writeValueAsString(Map.of("reason", reason));
        return post("/super-admin/institutions/" + institutionId + "/suspend", body, true).path("data");
    }

    public JsonNode activateInstitution(String institutionId) throws IOException, InterruptedException {
        return post("/super-admin/institutions/" + institutionId + "/activate", "{}", true).path("data");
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

    public JsonNode createAnnouncement(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/notifications/announcements", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode createSupportTicket(Map<String, Object> payload) throws IOException, InterruptedException {
        return post("/support/tickets", objectMapper.writeValueAsString(payload), true).path("data");
    }

    public JsonNode updateSchoolBranding(Map<String, Object> payload) throws IOException, InterruptedException {
        return patch("/institutions/current/branding", objectMapper.writeValueAsString(payload), true).path("data");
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
