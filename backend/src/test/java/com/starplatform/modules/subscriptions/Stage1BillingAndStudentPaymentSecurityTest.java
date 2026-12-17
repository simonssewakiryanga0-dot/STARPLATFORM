package com.starplatform.modules.subscriptions;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.portal.controller.PortalController;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentResultDto;
import com.starplatform.modules.portal.service.StudentPortalService;
import com.starplatform.modules.portal.service.TeacherPortalService;
import com.starplatform.modules.subscriptions.controller.SchoolBillingController;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SchoolBillingOverviewDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionCheckoutResultDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SubscriptionPaymentDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionBillingDtos.SuperAdminSubscriptionRevenueDto;
import com.starplatform.modules.subscriptions.service.SubscriptionBillingService;
import com.starplatform.modules.superadmin.controller.SuperAdminPaymentController;
import com.starplatform.modules.superadmin.service.SuperAdminPaymentService;
import com.starplatform.security.JwtAuthenticationFilter;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        SchoolBillingController.class,
        SuperAdminPaymentController.class,
        PortalController.class
})
@Import({
        SecurityConfig.class,
        CorsProperties.class,
        JwtProperties.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        RequestIdFilter.class,
        GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class Stage1BillingAndStudentPaymentSecurityTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;

    @MockitoBean private SubscriptionBillingService billingService;
    @MockitoBean private SuperAdminPaymentService superAdminPaymentService;
    @MockitoBean private TeacherPortalService teacherPortalService;
    @MockitoBean private StudentPortalService studentPortalService;
    @MockitoBean private LocalFileStorageService fileStorageService;

    @Test
    void schoolAdminCanCheckoutDownloadReceiptAndCannotForgeAnotherSchoolHeader() throws Exception {
        UUID schoolA = UUID.randomUUID();
        UUID schoolB = UUID.randomUUID();
        UUID payId = UUID.randomUUID();
        String tokenA = tokenFor("SCHOOL_ADMIN", schoolA, false);

        when(billingService.getSchoolBillingOverview(any())).thenReturn(new SchoolBillingOverviewDto(
                schoolA, "KSA", "Kampala Star Academy", null, null, List.of(), BigDecimal.ZERO, "UGX", List.of()
        ));

        mockMvc.perform(get("/api/v1/billing/subscription/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.institutionCode").value("KSA"));

        // Forged X-Institution-ID header rejected
        mockMvc.perform(get("/api/v1/billing/subscription/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, schoolB.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));

        SubscriptionPaymentDto payDto = new SubscriptionPaymentDto(
                payId, schoolA, "KSA", "Kampala Star Academy", UUID.randomUUID(), UUID.randomUUID(),
                "PRO_TERMLY", "Pro Termly", "TERMLY", new BigDecimal("450000"), "UGX",
                "MTN_MOMO", "+256772111222", "COMPLETED", "REF-1", "SP-SUB-2026-00001-AAAA",
                null, Instant.now(), Instant.now()
        );
        when(billingService.checkoutSubscription(any(), any()))
                .thenReturn(new SubscriptionCheckoutResultDto(payDto, null, false));

        mockMvc.perform(post("/api/v1/billing/subscription/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planCode":"PRO_TERMLY","billingPeriods":1,"paymentMethod":"MTN_MOMO","payerPhone":"+256772111222","idempotencyKey":"key-sub-1"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.payment.receiptNumber").value("SP-SUB-2026-00001-AAAA"));

        when(billingService.generateReceiptPdf(any(), eq(payId)))
                .thenReturn(new SubscriptionBillingService.GeneratedSubscriptionReceipt(
                        "%PDF-1.4\nSUB-RECEIPT".getBytes(StandardCharsets.UTF_8), "sub-receipt.pdf"
                ));

        mockMvc.perform(get("/api/v1/billing/subscription/payments/" + payId + "/receipt/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));

        // School Admin cannot access Super Admin subscription revenue
        mockMvc.perform(get("/api/v1/super-admin/payments/subscriptions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void superAdminCanViewSubscriptionRevenueAndDownloadReceiptPdf() throws Exception {
        UUID payId = UUID.randomUUID();
        String saToken = tokenFor("SUPER_ADMIN", null, true);

        when(billingService.getSuperAdminSubscriptionRevenue(any()))
                .thenReturn(new SuperAdminSubscriptionRevenueDto(new BigDecimal("1500000"), 2, 2, "UGX", List.of()));

        mockMvc.perform(get("/api/v1/super-admin/payments/subscriptions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + saToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRevenueUgx").value(1500000));

        when(billingService.generateReceiptPdf(any(), eq(payId)))
                .thenReturn(new SubscriptionBillingService.GeneratedSubscriptionReceipt(
                        "%PDF-1.4\nSA-SUB-RECEIPT".getBytes(StandardCharsets.UTF_8), "sa-sub-receipt.pdf"
                ));

        mockMvc.perform(get("/api/v1/super-admin/payments/subscriptions/" + payId + "/receipt/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + saToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }

    @Test
    void studentCanSubmitOwnFeePaymentAndCannotAccessBillingOrSuperAdminEndpoints() throws Exception {
        UUID schoolId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        String studentToken = tokenFor("STUDENT", schoolId, false);
        String schoolAdminToken = tokenFor("SCHOOL_ADMIN", schoolId, false);

        StudentPaymentResultDto created = new StudentPaymentResultDto(
                UUID.randomUUID(), schoolId, UUID.randomUUID(), invoiceId, "INV-2026-0001",
                "FP-2026-00001-STU1", new BigDecimal("200000"), new BigDecimal("400000"),
                "PARTIAL", "UGX", "MOBILE_MONEY", "STUDENT", "+256772333444", "STU-REF-1",
                "COMPLETED", LocalDate.now(), Instant.now(), false
        );
        when(studentPortalService.submitOwnPayment(any(), any())).thenReturn(created);

        mockMvc.perform(post("/api/v1/portal/student/me/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceId":"%s","amount":200000,"paymentMethod":"MOBILE_MONEY","payerPhone":"+256772333444","idempotencyKey":"stu-pay-001"}
                                """.formatted(invoiceId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.payerRole").value("STUDENT"))
                .andExpect(jsonPath("$.data.receiptNumber").value("FP-2026-00001-STU1"));

        // Student cannot access School Admin billing
        mockMvc.perform(get("/api/v1/billing/subscription/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // School Admin cannot invoke Student self-payment endpoint
        mockMvc.perform(post("/api/v1/portal/student/me/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceId":"%s","amount":200000,"paymentMethod":"MOBILE_MONEY","idempotencyKey":"stu-pay-002"}
                                """.formatted(invoiceId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    private String tokenFor(String role, UUID institutionId, boolean superAdmin) {
        StarPrincipal principal = new StarPrincipal(
                UUID.randomUUID(),
                role.toLowerCase() + "@star.ug",
                "Test",
                role,
                institutionId,
                superAdmin,
                List.of(role),
                List.of(),
                UUID.randomUUID()
        );
        return jwtService.generateAccessToken(principal);
    }
}
