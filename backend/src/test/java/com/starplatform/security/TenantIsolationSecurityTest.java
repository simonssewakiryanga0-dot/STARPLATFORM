package com.starplatform.security;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.modules.institutions.controller.InstitutionContextController;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security proof tests demonstrating strict multi-tenant school isolation:
 * School A can NEVER view School B's records or forge X-Institution-ID.
 */
@WebMvcTest(controllers = InstitutionContextController.class)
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
class TenantIsolationSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private InstitutionRepository institutionRepository;

    @Test
    void schoolAdminCanAccessOwnInstitution() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        Institution schoolA = buildInstitution(schoolAId, "TTJS", "T & T Junior School");
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));

        String token = tokenForSchoolAdmin(schoolAId);

        mockMvc.perform(get("/api/v1/institutions/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("TTJS"))
                .andExpect(jsonPath("$.data.name").value("T & T Junior School"));
    }

    @Test
    void schoolAAdminIsBlockedFromAccessingSchoolBById() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID schoolBId = UUID.randomUUID();
        String token = tokenForSchoolAdmin(schoolAId);

        mockMvc.perform(get("/api/v1/institutions/" + schoolBId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void schoolAAdminIsBlockedWhenSpoofingSchoolBHeader() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID schoolBId = UUID.randomUUID();
        String token = tokenForSchoolAdmin(schoolAId);

        mockMvc.perform(get("/api/v1/institutions/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, schoolBId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));
    }

    @Test
    void superAdminCanInspectAuthorizedSchoolById() throws Exception {
        UUID schoolBId = UUID.randomUUID();
        Institution schoolB = buildInstitution(schoolBId, "VPS", "Victoria Primary School");
        when(institutionRepository.findById(schoolBId)).thenReturn(Optional.of(schoolB));

        StarPrincipal superAdmin = new StarPrincipal(
                UUID.randomUUID(), "owner@starplatform.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"), List.of("institution.manage"), UUID.randomUUID()
        );
        String token = jwtService.generateAccessToken(superAdmin);

        mockMvc.perform(get("/api/v1/institutions/" + schoolBId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("VPS"))
                .andExpect(jsonPath("$.data.name").value("Victoria Primary School"));
    }

    private String tokenForSchoolAdmin(UUID schoolId) {
        StarPrincipal principal = new StarPrincipal(
                UUID.randomUUID(),
                "admin@schoola.ac.ug",
                "School",
                "Admin",
                schoolId,
                false,
                List.of("SCHOOL_ADMIN"),
                List.of("student.read"),
                UUID.randomUUID()
        );
        return jwtService.generateAccessToken(principal);
    }

    private Institution buildInstitution(UUID id, String code, String name) {
        Institution inst = new Institution();
        ReflectionTestUtils.setField(inst, "id", id);
        inst.setInstitutionCode(code);
        inst.setInstitutionName(name);
        inst.setInstitutionType(Institution.InstitutionType.PRIMARY);
        inst.setEmail("info@" + code.toLowerCase() + ".ac.ug");
        inst.setDistrict("Kampala");
        inst.setCountryCode("UG");
        return inst;
    }
}
