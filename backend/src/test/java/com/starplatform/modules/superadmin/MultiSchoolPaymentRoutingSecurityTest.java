package com.starplatform.modules.superadmin;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.modules.finance.controller.FinanceController;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.portal.controller.ParentPortalController;
import com.starplatform.modules.portal.service.ParentPortalService;
import com.starplatform.modules.superadmin.controller.SuperAdminPaymentController;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.PlatformPaymentsSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentsResponseDto;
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
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 6: End-to-end Spring Security MockMvc verification of multi-school payment routing
 * and server-side tenant authorization across Parent, School Admin, and Super Admin roles.
 */
@WebMvcTest(controllers = {
        SuperAdminPaymentController.class,
        FinanceController.class,
        ParentPortalController.class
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
class MultiSchoolPaymentRoutingSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SuperAdminPaymentService superAdminPaymentService;

    @MockitoBean
    private FinanceService financeService;

    @MockitoBean
    private ParentPortalService parentPortalService;

    @Test
    void schoolAdminCannotAccessSuperAdminPaymentsAndCannotForgeAnotherSchoolHeader() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID schoolBId = UUID.randomUUID();
        String schoolAdminToken = tokenForSchoolAdmin(schoolAId);

        // 1. School Admin is forbidden from Super Admin aggregated payment summary
        mockMvc.perform(get("/api/v1/super-admin/payments/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // 2. School Admin forging School B's X-Institution-ID on /api/v1/finance/payments is rejected
        mockMvc.perform(get("/api/v1/finance/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, schoolBId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));

        // 3. School Admin CAN list own school's payments
        when(financeService.listPayments(schoolAId)).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/finance/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void parentCannotAccessSchoolFinanceOrSuperAdminPaymentsAndCannotForgeInstitutionHeader() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID schoolBId = UUID.randomUUID();
        String parentToken = tokenForParent(schoolAId);

        mockMvc.perform(get("/api/v1/finance/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + parentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/super-admin/payments/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + parentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/portal/parent/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + parentToken)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, schoolBId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));
    }

    @Test
    void superAdminCanViewAggregatedSummaryMustSelectSchoolBeforeActingAndCanDownloadScopedReceipt() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        String superAdminToken = tokenForSuperAdmin();

        // 1. Super Admin views aggregated cross-school summary
        when(superAdminPaymentService.getPlatformPaymentSummary(any(StarPrincipal.class)))
                .thenReturn(new PlatformPaymentsSummaryDto(
                        2, 5,
                        new BigDecimal("3000000"), new BigDecimal("2100000"), new BigDecimal("900000"),
                        "UGX", List.of()
                ));

        mockMvc.perform(get("/api/v1/super-admin/payments/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalSchools").value(2))
                .andExpect(jsonPath("$.data.totalCollected").value(2100000));

        // 2. Super Admin calling school-scoped endpoint without institutionId is rejected server-side
        when(superAdminPaymentService.listSchoolPayments(any(StarPrincipal.class), isNull()))
                .thenThrow(new BusinessValidationException("SCHOOL_SELECTION_REQUIRED", "Super Admin must explicitly select a school"));

        mockMvc.perform(get("/api/v1/super-admin/payments/school")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("SCHOOL_SELECTION_REQUIRED"));

        // 3. Super Admin calling /api/v1/finance/payments without selecting X-Institution-ID is rejected by TenantGuard
        mockMvc.perform(get("/api/v1/finance/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isForbidden());

        // 4. Super Admin explicitly selecting School A retrieves School A payments & PDF receipt
        when(superAdminPaymentService.listSchoolPayments(any(StarPrincipal.class), eq(schoolAId)))
                .thenReturn(new ScopedSchoolPaymentsResponseDto(
                        schoolAId, "KSA", "Kampala Star Academy",
                        new BigDecimal("1000000"), new BigDecimal("600000"), new BigDecimal("400000"),
                        "UGX", List.of()
                ));

        mockMvc.perform(get("/api/v1/super-admin/payments/schools/" + schoolAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.institutionCode").value("KSA"));

        when(superAdminPaymentService.downloadSchoolPaymentReceiptPdf(any(StarPrincipal.class), eq(schoolAId), eq(paymentId)))
                .thenReturn(new SuperAdminPaymentService.GeneratedSchoolReceipt("%PDF-1.4".getBytes(), "fee-receipt-FP-1.pdf"));

        mockMvc.perform(get("/api/v1/super-admin/payments/schools/" + schoolAId + "/" + paymentId + "/receipt/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }

    private String tokenForSuperAdmin() {
        return jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "owner@starplatform.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"),
                List.of("platform.dashboard.view", "finance.manage"),
                UUID.randomUUID()
        ));
    }

    private String tokenForSchoolAdmin(UUID schoolId) {
        return jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "admin@schoola.ug", "Sarah", "Kato",
                schoolId, false, List.of("SCHOOL_ADMIN"),
                List.of("finance.manage", "student.read"),
                UUID.randomUUID()
        ));
    }

    private String tokenForParent(UUID schoolId) {
        return jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "parent@schoola.ug", "Grace", "Namono",
                schoolId, false, List.of("PARENT"),
                List.of("parent.portal.read", "parent.payment.create"),
                UUID.randomUUID()
        ));
    }
}
