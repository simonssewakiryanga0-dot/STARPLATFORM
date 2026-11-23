package com.starplatform.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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

    public JsonNode getSuperAdminDashboard() throws IOException, InterruptedException {
        return get("/super-admin/dashboard", true).path("data");
    }

    public JsonNode getSchoolDashboard() throws IOException, InterruptedException {
        return get("/school/dashboard", true).path("data");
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
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("X-Request-ID", UUID.randomUUID().toString())
                .GET();

        if (authenticated && accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }

        return send(builder.build());
    }

    private JsonNode post(String path, String jsonBody, boolean authenticated) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("X-Request-ID", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody));

        if (authenticated && accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }

        return send(builder.build());
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode root = objectMapper.readTree(response.body());
        if (response.statusCode() >= 400) {
            String message = root.path("message").asText("API request failed (" + response.statusCode() + ")");
            throw new IOException(message);
        }
        return root;
    }
}
