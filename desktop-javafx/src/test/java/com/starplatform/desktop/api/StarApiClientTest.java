package com.starplatform.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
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

        server.createContext("/api/v1/auth/login", exchange -> {
            byte[] body = """
                    {"success":true,"message":"Login successful","data":{"accessToken":"jwt-test-123","user":{"firstName":"Admin","superAdmin":false,"institution":{"name":"T & T Junior School"}}}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/api/v1/school/dashboard", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = """
                    {"success":true,"data":{"totalStudents":1245}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/api/v1/auth/logout", exchange -> {
            byte[] body = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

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
}
