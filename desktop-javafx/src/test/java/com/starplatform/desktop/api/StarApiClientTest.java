package com.starplatform.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.desktop.ui.UiComponents;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarApiClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private StarApiClient client;
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>();
    private final AtomicReference<String> lastMethod = new AtomicReference<>();
    private final AtomicReference<String> lastAcceptHeader = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);

        server.createContext("/api/v1/auth/login", exchange -> respond(exchange, 200, """
                {"success":true,"message":"Login successful","data":{"accessToken":"jwt-test-123","user":{"firstName":"Admin","superAdmin":false,"roles":["SCHOOL_ADMIN"],"institution":{"name":"T & T Junior School"}}}}
                """));

        server.createContext("/api/v1/school/dashboard", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, """
                    {"success":true,"data":{"totalStudents":1245,"totalTeachers":62,"totalClasses":18,"totalSubjects":12}}
                    """);
        });

        server.createContext("/api/v1/super-admin/institutions", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastMethod.set(exchange.getRequestMethod());
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/suspend")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"id":"inst-1","status":"SUSPENDED"}}
                        """);
            } else if (path.endsWith("/activate")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"id":"inst-1","status":"ACTIVE"}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":{"items":[{"id":"inst-1","institutionCode":"KSA","institutionName":"Kampala Star Academy","status":"ACTIVE"}],"pagination":{"page":0,"size":25,"totalElements":1,"totalPages":1}}}
                        """);
            }
        });

        server.createContext("/api/v1/support/tickets", exchange -> {
            lastMethod.set(exchange.getRequestMethod());
            if (exchange.getRequestURI().getPath().endsWith("/status")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"id":"tkt-1","referenceNumber":"STAR-TKT-001","status":"RESOLVED","resolutionNotes":"Done"}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":[{"id":"tkt-1","referenceNumber":"STAR-TKT-001","subject":"Need help","status":"OPEN"}]}
                        """);
            }
        });

        server.createContext("/api/v1/students", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastMethod.set(exchange.getRequestMethod());
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/portal-account")) {
                if ("GET".equals(exchange.getRequestMethod())) {
                    respond(exchange, 200, """
                            {"success":true,"data":{"linked":false}}
                            """);
                } else {
                    respond(exchange, 201, """
                            {"success":true,"data":{"userId":"usr-stu-1","username":"KSA-2026-0001","roleName":"STUDENT","temporaryPassword":"Star#99Temp","generatedPassword":true}}
                            """);
                }
            } else if (path.endsWith("/portal-account/reset-password")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"userId":"usr-stu-1","username":"KSA-2026-0001","temporaryPassword":"Reset#2026!","generatedPassword":true}}
                        """);
            } else if (path.endsWith("/portal-account/status")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"linked":true,"accountStatus":"SUSPENDED","membershipStatus":"SUSPENDED"}}
                        """);
            } else {
                respond(exchange, 201, """
                        {"success":true,"data":{"id":"stu-1","admissionNumber":"KSA-2026-0001","firstName":"Grace","lastName":"Namukasa","portalAccountLinked":true}}
                        """);
            }
        });

        server.createContext("/api/v1/teachers", exchange -> {
            lastMethod.set(exchange.getRequestMethod());
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/portal-account")) {
                if ("GET".equals(exchange.getRequestMethod())) {
                    respond(exchange, 200, """
                            {"success":true,"data":{"linked":true,"username":"KSA-TEA-001","roleName":"TEACHER","accountStatus":"ACTIVE","membershipStatus":"ACTIVE"}}
                            """);
                } else {
                    respond(exchange, 201, """
                            {"success":true,"data":{"userId":"usr-tea-1","username":"KSA-TEA-001","roleName":"TEACHER","temporaryPassword":"Tea#2026!","generatedPassword":true}}
                            """);
                }
            } else if (path.endsWith("/portal-account/status")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"linked":true,"accountStatus":"ACTIVE","membershipStatus":"ACTIVE"}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":{"items":[],"pagination":{"totalElements":0}}}
                        """);
            }
        });

        server.createContext("/api/v1/finance/summary", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, """
                    {"success":true,"data":{"currencyCode":"UGX","totalIncome":4500000,"pendingFees":500000,"totalExpenses":1200000,"netBalance":3300000}}
                    """);
        });

        server.createContext("/api/v1/portal/teacher/me", exchange -> {
            lastMethod.set(exchange.getRequestMethod());
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/attendance/sessions")) {
                respond(exchange, 201, """
                        {"success":true,"data":{"id":"sess-1","sessionType":"SUBJECT","status":"OPEN"}}
                        """);
            } else if (path.endsWith("/records")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"sessionId":"sess-1","totalStudents":1,"presentCount":1,"absentCount":0}}
                        """);
            } else if (path.endsWith("/marks")) {
                respond(exchange, 201, """
                        {"success":true,"data":{"id":"mark-1","marksObtained":88.5,"maximumMarks":100}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":{"teacher":{"staffNumber":"KSA-TEA-001"},"assignments":[{"id":"a-1","unitName":"S1-A"}],"students":[],"attendanceSessions":[],"classPerformance":[]}}
                        """);
            }
        });

        server.createContext("/api/v1/portal/student/me", exchange -> {
            lastAcceptHeader.set(exchange.getRequestHeaders().getFirst("Accept"));
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/report-card/pdf")) {
                byte[] pdf = "%PDF-1.4\nSTAR-REPORT".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/pdf");
                exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"KSA-2026-0001-report.pdf\"");
                exchange.sendResponseHeaders(200, pdf.length);
                exchange.getResponseBody().write(pdf);
                exchange.close();
            } else if (path.endsWith("/receipt/pdf")) {
                if (path.contains("forbidden-pay")) {
                    respond(exchange, 403, """
                            {"success":false,"code":"FORBIDDEN","message":"Cannot download another student's receipt"}
                            """);
                } else {
                    byte[] pdf = "%PDF-1.4\nSTAR-RECEIPT".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/pdf");
                    exchange.getResponseHeaders().add("Content-Disposition", "inline; filename=\"receipt-100.pdf\"");
                    exchange.sendResponseHeaders(200, pdf.length);
                    exchange.getResponseBody().write(pdf);
                    exchange.close();
                }
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":{"student":{"admissionNumber":"KSA-2026-0004"},"enrollments":[],"results":[],"attendance":{"attendancePercentage":95},"finance":{"currencyCode":"UGX","totalBalance":0},"library":{"activeLoansCount":1}}}
                        """);
            }
        });

        server.createContext("/api/v1/portal/parent/me", exchange -> respond(exchange, 200, """
                {"success":true,"data":{"school":{"name":"T & T Junior School"},"totalBilled":750000,"totalPaid":600000,"totalBalance":150000,"currencyCode":"UGX","children":[{"student":{"id":"stu-1","admissionNumber":"KSA-2026-0001","firstName":"Grace","lastName":"Nankinga","status":"ACTIVE"},"relationship":"MOTHER","activeClassName":"P.5 A","totalBalance":150000,"invoices":[]}]}}
                """));

        server.createContext("/api/v1/billing/subscription", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/checkout")) {
                respond(exchange, 201, """
                        {"success":true,"data":{"payment":{"id":"subp-1","receiptNumber":"SP-SUB-2026-00001-TEST","amountUgx":450000},"idempotentReplay":false}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"success":true,"data":{"institutionCode":"KSA","totalPaidUgx":450000,"availablePlans":[],"payments":[]}}
                        """);
            }
        });

        server.createContext("/api/v1/super-admin/payments/subscriptions", exchange -> respond(exchange, 200, """
                {"success":true,"data":{"totalRevenueUgx":900000,"totalPaymentsCount":2,"payingSchoolsCount":2,"currencyCode":"UGX","payments":[]}}
                """));

        server.createContext("/api/v1/super-admin/payments/schools/", exchange -> {
            lastMethod.set(exchange.getRequestMethod());
            respond(exchange, 200, """
                    {"success":true,"data":{"institutionId":"inst-1","institutionCode":"KSA","institutionName":"Kampala Star Academy","flutterwaveSubaccountId":"RS_KSA_001","settlementBankName":"Stanbic Bank Uganda","settlementAccountMasked":"****4321","platformFeePercent":1.5,"configured":true}}
                    """);
        });

        server.createContext("/api/v1/payments/gateway", exchange -> {
            lastMethod.set(exchange.getRequestMethod());
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/config")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"activeProvider":"SANDBOX","flutterwaveConfigured":false,"sandboxMode":true,"currencyCode":"UGX","supportedMethods":["MTN_MOMO","AIRTEL_MONEY","CARD","BANK_TRANSFER"]}}
                        """);
            } else if (path.endsWith("/initiate")) {
                respond(exchange, 201, """
                        {"success":true,"data":{"id":"int-1","paymentScope":"SUBSCRIPTION","provider":"SANDBOX","txRef":"STAR-SUB-2026-TEST","amountUgx":450000,"currencyCode":"UGX","status":"PENDING"}}
                        """);
            } else if (path.endsWith("/verify") || path.endsWith("/sandbox-confirm")) {
                respond(exchange, 200, """
                        {"success":true,"data":{"id":"int-1","paymentScope":"SUBSCRIPTION","provider":"SANDBOX","txRef":"STAR-SUB-2026-TEST","amountUgx":450000,"currencyCode":"UGX","status":"COMPLETED","settledSubscriptionPaymentId":"subp-1"}}
                        """);
            } else {
                respond(exchange, 404, "{\"success\":false,\"message\":\"Not found\"}");
            }
        });

        server.createContext("/api/v1/auth/change-password", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastMethod.set(exchange.getRequestMethod());
            respond(exchange, 200, "{\"success\":true,\"message\":\"Password changed successfully\"}");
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
    void supportsInstitutionsStudentsFinanceAndPatchStatusEndpoints() throws Exception {
        client.login("admin@ttjs.ac.ug", "StrongPass#2026");

        JsonNode institutions = client.listInstitutions("Kampala", 25);
        assertEquals("KSA", institutions.path("items").get(0).path("institutionCode").asText());
        assertEquals(1L, UiComponents.extractTotalCount(institutions));

        JsonNode suspended = client.suspendInstitution("inst-1", "Overdue invoice");
        assertEquals("PATCH", lastMethod.get());
        assertEquals("SUSPENDED", suspended.path("status").asText());

        JsonNode activated = client.activateInstitution("inst-1");
        assertEquals("PATCH", lastMethod.get());
        assertEquals("ACTIVE", activated.path("status").asText());

        JsonNode updatedTicket = client.updateSupportTicketStatus("tkt-1", "RESOLVED", "Done");
        assertEquals("PATCH", lastMethod.get());
        assertEquals("RESOLVED", updatedTicket.path("status").asText());

        JsonNode createdStudent = client.createStudent(Map.of("firstName", "Grace", "lastName", "Namukasa"));
        assertEquals("KSA-2026-0001", createdStudent.path("admissionNumber").asText());

        JsonNode finance = client.getFinanceSummary();
        assertEquals("UGX", finance.path("currencyCode").asText());
        assertEquals(4500000, finance.path("totalIncome").asInt());
    }

    @Test
    void supportsTeacherAndStudentPortalAccountProvisioningLifecycle() throws Exception {
        client.login("admin@ttjs.ac.ug", "StrongPass#2026");

        JsonNode unlinked = client.getStudentPortalAccount("stu-1");
        assertFalse(unlinked.path("linked").asBoolean());

        JsonNode provisioned = client.provisionStudentPortalAccount("stu-1", Map.of("username", "KSA-2026-0001"));
        assertEquals("Star#99Temp", provisioned.path("temporaryPassword").asText());
        assertTrue(provisioned.path("generatedPassword").asBoolean());

        JsonNode reset = client.resetStudentPortalPassword("stu-1", Map.of());
        assertEquals("Reset#2026!", reset.path("temporaryPassword").asText());

        JsonNode suspended = client.updateStudentPortalAccountStatus("stu-1", "SUSPENDED");
        assertEquals("PATCH", lastMethod.get());
        assertEquals("SUSPENDED", suspended.path("accountStatus").asText());

        JsonNode teacherStatus = client.getTeacherPortalAccount("tea-1");
        assertTrue(teacherStatus.path("linked").asBoolean());
        assertEquals("TEACHER", teacherStatus.path("roleName").asText());
    }

    @Test
    void supportsTeacherAndStudentLivePortalsAndPdfDownloads() throws Exception {
        client.login("teacher@ttjs.ac.ug", "StrongPass#2026");

        JsonNode teacherOverview = client.getTeacherPortalOverview();
        assertEquals("KSA-TEA-001", teacherOverview.path("teacher").path("staffNumber").asText());

        JsonNode session = client.createTeacherAttendanceSession(Map.of("academicUnitId", "u-1", "sessionDate", "2026-12-15"));
        assertEquals("sess-1", session.path("id").asText());

        JsonNode summary = client.submitTeacherAttendanceRecords("sess-1",
                Map.of("entries", List.of(Map.of("studentId", "stu-1", "status", "PRESENT")), "markSessionCompleted", true));
        assertEquals(1, summary.path("presentCount").asInt());

        JsonNode marks = client.enterTeacherMarks(Map.of("enrollmentId", "enr-1", "assessmentComponentId", "c-1", "marksObtained", 88.5));
        assertEquals(88.5, marks.path("marksObtained").asDouble(), 0.01);

        JsonNode studentOverview = client.getStudentPortalOverview();
        assertEquals("KSA-2026-0004", studentOverview.path("student").path("admissionNumber").asText());

        StarApiClient.PdfDocument reportPdf = client.downloadOwnReportCardPdf(null, null);
        assertEquals("KSA-2026-0001-report.pdf", reportPdf.filename());
        assertArrayEquals("%PDF-1.4\nSTAR-REPORT".getBytes(StandardCharsets.UTF_8), reportPdf.bytes());
        assertTrue(lastAcceptHeader.get().contains("application/pdf"));
        assertTrue(lastAcceptHeader.get().contains("application/json"));

        StarApiClient.PdfDocument receiptPdf = client.downloadOwnPaymentReceiptPdf("pay-100");
        assertEquals("receipt-100.pdf", receiptPdf.filename());

        IOException forbiddenEx = assertThrows(IOException.class,
                () -> client.downloadOwnPaymentReceiptPdf("forbidden-pay"));
        assertTrue(forbiddenEx.getMessage().contains("another student's receipt"));
    }

    @Test
    void resolvesPrimaryRoleConsistentlyAcrossAllSupportedRoles() throws Exception {
        assertEquals("SUPER_ADMIN", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":true,\"roles\":[\"SCHOOL_ADMIN\"]}")));
        assertEquals("SUPER_ADMIN", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"SUPER_ADMIN\"]}")));
        assertEquals("SCHOOL_ADMIN", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"SCHOOL_ADMIN\"]}")));
        assertEquals("TEACHER", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"TEACHER\"]}")));
        assertEquals("TEACHER", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"LECTURER\"]}")));
        assertEquals("TEACHER", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"INSTRUCTOR\"]}")));
        assertEquals("ACCOUNTANT", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"ACCOUNTANT\"]}")));
        assertEquals("PARENT", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"PARENT\"]}")));
        assertEquals("PARENT", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"ROLE_PARENT\"]}")));
        assertEquals("PARENT", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"GUARDIAN\"]}")));
        assertEquals("STUDENT", StarApiClient.resolvePrimaryRole(mapper.readTree("{\"superAdmin\":false,\"roles\":[\"STUDENT\"]}")));
    }

    @Test
    void supportsParentPortalOverviewEndpoint() throws Exception {
        client.login("parent@ttjs.ac.ug", "StrongPass#2026");
        JsonNode overview = client.getParentPortalOverview();
        assertEquals("T & T Junior School", overview.path("school").path("name").asText());
        assertEquals(1, overview.path("children").size());
        assertEquals("KSA-2026-0001", overview.path("children").get(0).path("student").path("admissionNumber").asText());
        assertEquals(150000, overview.path("totalBalance").asInt());
    }

    @Test
    void supportsStage1BillingAndSuperAdminSubscriptionRevenueEndpoints() throws Exception {
        client.login("admin@ttjs.ac.ug", "StrongPass#2026");

        JsonNode billing = client.getSchoolBillingOverview();
        assertEquals("KSA", billing.path("institutionCode").asText());
        assertEquals(450000, billing.path("totalPaidUgx").asInt());

        JsonNode checkout = client.checkoutSubscription(Map.of(
                "planCode", "PRO_TERMLY", "billingPeriods", 1,
                "paymentMethod", "MTN_MOMO", "idempotencyKey", "dsk-sub-1"
        ));
        assertEquals("SP-SUB-2026-00001-TEST", checkout.path("payment").path("receiptNumber").asText());

        JsonNode rev = client.getSuperAdminSubscriptionRevenue();
        assertEquals(900000, rev.path("totalRevenueUgx").asInt());
        assertEquals(2, rev.path("payingSchoolsCount").asInt());
    }

    @Test
    void supportsChangeOwnPasswordEndpointWithBearerToken() throws Exception {
        client.login("student@ttjs.ac.ug", "TempPass#2026");
        client.changeOwnPassword("TempPass#2026", "NewStrongPass#2026!");
        assertEquals("POST", lastMethod.get());
        assertEquals("Bearer jwt-test-123", lastAuthHeader.get());
    }

    @Test
    void supportsOptionCFlutterwaveGatewayAndSchoolPayoutSubaccountEndpoints() throws Exception {
        client.login("superadmin@starplatform.ug", "StrongPass#2026");

        JsonNode cfg = client.getPaymentGatewayConfig();
        assertEquals("SANDBOX", cfg.path("activeProvider").asText());
        assertTrue(cfg.path("sandboxMode").asBoolean());

        JsonNode initiated = client.initiateGatewayPayment(Map.of(
                "paymentScope", "SUBSCRIPTION",
                "planCode", "PRO_TERMLY",
                "billingPeriods", 1,
                "paymentMethod", "MTN_MOMO",
                "idempotencyKey", "dsk-gw-1"
        ));
        assertEquals("PENDING", initiated.path("status").asText());
        assertEquals("STAR-SUB-2026-TEST", initiated.path("txRef").asText());

        JsonNode confirmed = client.confirmSandboxGatewayPayment("int-1");
        assertEquals("COMPLETED", confirmed.path("status").asText());
        assertEquals("subp-1", confirmed.path("settledSubscriptionPaymentId").asText());

        JsonNode verified = client.verifyGatewayPayment("int-1");
        assertEquals("COMPLETED", verified.path("status").asText());

        JsonNode payout = client.getSchoolPayoutConfig("inst-1");
        assertEquals("RS_KSA_001", payout.path("flutterwaveSubaccountId").asText());
        assertTrue(payout.path("configured").asBoolean());

        JsonNode updatedPayout = client.updateSchoolPayoutConfig("inst-1", Map.of(
                "flutterwaveSubaccountId", "RS_KSA_001",
                "settlementBankName", "Stanbic Bank Uganda",
                "settlementAccountMasked", "****4321",
                "platformFeePercent", 1.5
        ));
        assertEquals("PATCH", lastMethod.get());
        assertEquals("RS_KSA_001", updatedPayout.path("flutterwaveSubaccountId").asText());
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
