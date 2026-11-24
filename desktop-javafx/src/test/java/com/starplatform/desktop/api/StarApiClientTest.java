package com.starplatform.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarApiClientTest {

    private HttpServer server;
    private StarApiClient client;
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);

        server.createContext("/api/v1/auth/login", exchange -> respond(exchange, 200, """
                {"success":true,"message":"Login successful","data":{"accessToken":"jwt-test-123","user":{"firstName":"Admin","superAdmin":false,"institution":{"name":"T & T Junior School"}}}}
                """));

        server.createContext("/api/v1/school/dashboard", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, """
                    {"success":true,"data":{"totalStudents":1245,"totalTeachers":62,"totalClasses":18,"totalSubjects":12}}
                    """);
        });

        server.createContext("/api/v1/super-admin/institutions", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, """
                    {"success":true,"data":{"items":[{"id":"inst-1","institutionCode":"KSA","institutionName":"Kampala Star Academy","status":"ACTIVE"}]}}
                    """);
        });

        server.createContext("/api/v1/students", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 201, """
                    {"success":true,"data":{"id":"stu-1","admissionNumber":"KSA-2026-0001","firstName":"Grace","lastName":"Namukasa"}}
                    """);
        });

        server.createContext("/api/v1/finance/summary", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, """
                    {"success":true,"data":{"currencyCode":"UGX","totalIncome":4500000,"pendingFees":500000,"totalExpenses":1200000,"netBalance":3300000}}
                    """);
        });

        server.createContext("/api/v1/auth/logout", exchange -> respond(exchange, 200, "{\"success\":true}"));

        server.start();
        int port = server.getAddress().getPort();
        client = new StarApiClient("http://localhost:" + port + "/api/v1");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void loginStoresTokenAttachesBearerHeaderAndClearsOnLogout() throws Exception {
        JsonNode loginData = client.login("admin@ttjs.ac.ug", "StrongPass#2026");
        assertTrue(client.isAuthenticated());
        assertEquals("T & T Junior School", loginData.path("user").path("institution").path("name").asText());

        JsonNode dash = client.getSchoolDashboard();
        assertEquals(1245, dash.path("totalStudents").asInt());
        assertEquals("Bearer jwt-test-123", lastAuthHeader.get());

        client.logout();
        assertFalse(client.isAuthenticated());
    }

    @Test
    void supportsInstitutionsStudentsAndFinanceEndpoints() throws Exception {
        client.login("admin@ttjs.ac.ug", "StrongPass#2026");

        JsonNode institutions = client.listInstitutions("Kampala", 25);
        assertEquals("KSA", institutions.path("items").get(0).path("institutionCode").asText());

        JsonNode createdStudent = client.createStudent(Map.of("firstName", "Grace", "lastName", "Namukasa"));
        assertEquals("KSA-2026-0001", createdStudent.path("admissionNumber").asText());

        JsonNode finance = client.getFinanceSummary();
        assertEquals("UGX", finance.path("currencyCode").asText());
        assertEquals(4500000, finance.path("totalIncome").asInt());
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
