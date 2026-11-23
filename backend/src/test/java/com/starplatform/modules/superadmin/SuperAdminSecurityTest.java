package com.starplatform.modules.superadmin;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.superadmin.controller.SuperAdminController;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.DashboardSummaryDto;
import com.starplatform.modules.superadmin.service.SuperAdminService;
import com.starplatform.security.JwtAuthenticationFilter;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies strict platform-owner isolation: School Admins, Teachers, and Students
 * can NEVER access Super Admin endpoints.
 */
@WebMvcTest(controllers = SuperAdminController.class)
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
class SuperAdminSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SuperAdminService superAdminService;

    @MockitoBean
    private AuditService auditService;

    @Test
    void schoolAdminIsDeniedAccessToSuperAdminDashboard() throws Exception {
        String schoolAdminToken = jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "admin@ttjs.ac.ug", "School", "Admin",
                UUID.randomUUID(), false, List.of("SCHOOL_ADMIN"), List.of("student.read"), UUID.randomUUID()
        ));

        mockMvc.perform(get("/api/v1/super-admin/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void superAdminCanAccessPlatformDashboard() throws Exception {
        when(superAdminService.getDashboardSummary())
                .thenReturn(new DashboardSummaryDto(5, 5, 0, 620, 5, 24, 0, List.of()));

        String superAdminToken = jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "owner@starplatform.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"), List.of("platform.dashboard.view"), UUID.randomUUID()
        ));

        mockMvc.perform(get("/api/v1/super-admin/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalInstitutions").value(5))
                .andExpect(jsonPath("$.data.activeInstitutions").value(5));
    }
}
