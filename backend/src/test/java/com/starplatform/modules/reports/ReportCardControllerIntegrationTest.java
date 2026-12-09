package com.starplatform.modules.reports;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.modules.reports.controller.ReportCardController;
import com.starplatform.modules.reports.service.ReportCardPdfGenerator;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.security.JwtAuthenticationFilter;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security & HTTP contract integration tests for GET /api/v1/reports/students/{studentId}/pdf.
 */
@WebMvcTest(controllers = ReportCardController.class)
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
class ReportCardControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ReportCardService reportCardService;

    private final ReportCardPdfGenerator pdfGenerator = new ReportCardPdfGenerator();

    private UUID ownSchoolId;
    private UUID anotherSchoolId;
    private UUID ownSchoolStudentId;
    private UUID otherSchoolStudentId;
    private UUID unknownStudentId;
    private String schoolAdminToken;
    private String superAdminToken;

    @BeforeEach
    void setUp() {
        ownSchoolId = UUID.randomUUID();
        anotherSchoolId = UUID.randomUUID();
        ownSchoolStudentId = UUID.randomUUID();
        otherSchoolStudentId = UUID.randomUUID();
        unknownStudentId = UUID.randomUUID();

        StarPrincipal schoolAdmin = new StarPrincipal(
                UUID.randomUUID(),
                "admin@kampalastar.ug",
                "School",
                "Admin",
                ownSchoolId,
                false,
                List.of("SCHOOL_ADMIN"),
                List.of("reportcard.generate"),
                UUID.randomUUID()
        );
        schoolAdminToken = "Bearer " + jwtService.generateAccessToken(schoolAdmin);

        StarPrincipal superAdmin = new StarPrincipal(
                UUID.randomUUID(),
                "superadmin@starplatform.ug",
                "Simon",
                "Ssewakiryanga",
                null,
                true,
                List.of("SUPER_ADMIN"),
                List.of("reportcard.generate"),
                UUID.randomUUID()
        );
        superAdminToken = "Bearer " + jwtService.generateAccessToken(superAdmin);
    }

    @Test
    void schoolAdminCanDownloadOwnSchoolStudentReportCard() throws Exception {
        byte[] samplePdf = createSamplePdf();
        when(reportCardService.generateStudentReportCardPdf(any(StarPrincipal.class), eq(ownSchoolStudentId), isNull(), isNull()))
                .thenReturn(samplePdf);

        mockMvc.perform(get("/api/v1/reports/students/" + ownSchoolStudentId + "/pdf")
                        .header(AUTHORIZATION, schoolAdminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attachment; filename=\"report-card-")))
                .andExpect(result -> {
                    byte[] pdf = result.getResponse().getContentAsByteArray();
                    assertTrue(pdf.length > 0);
                    assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
                });
    }

    @Test
    void schoolAdminCannotDownloadAnotherSchoolStudentReportCard() throws Exception {
        when(reportCardService.generateStudentReportCardPdf(any(StarPrincipal.class), eq(otherSchoolStudentId), isNull(), isNull()))
                .thenThrow(new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));

        mockMvc.perform(get("/api/v1/reports/students/" + otherSchoolStudentId + "/pdf")
                        .header(AUTHORIZATION, schoolAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("STUDENT_NOT_FOUND"));
    }

    @Test
    void forgedInstitutionHeaderIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/reports/students/" + ownSchoolStudentId + "/pdf")
                        .header(AUTHORIZATION, schoolAdminToken)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, anotherSchoolId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("CROSS_TENANT_ACCESS_DENIED"));
    }

    @Test
    void superAdminCanDownloadAuthorizedSchoolStudentReportCard() throws Exception {
        byte[] samplePdf = createSamplePdf();
        when(reportCardService.generateStudentReportCardPdf(any(StarPrincipal.class), eq(ownSchoolStudentId), isNull(), isNull()))
                .thenReturn(samplePdf);

        mockMvc.perform(get("/api/v1/reports/students/" + ownSchoolStudentId + "/pdf")
                        .header(AUTHORIZATION, superAdminToken)
                        .header(JwtAuthenticationFilter.INSTITUTION_HEADER, ownSchoolId.toString()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attachment; filename=\"report-card-")))
                .andExpect(result -> {
                    byte[] pdf = result.getResponse().getContentAsByteArray();
                    assertTrue(pdf.length > 0);
                    assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
                });
    }

    @Test
    void unknownStudentIdReturnsNotFound() throws Exception {
        when(reportCardService.generateStudentReportCardPdf(any(StarPrincipal.class), eq(unknownStudentId), isNull(), isNull()))
                .thenThrow(new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));

        mockMvc.perform(get("/api/v1/reports/students/" + unknownStudentId + "/pdf")
                        .header(AUTHORIZATION, schoolAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("STUDENT_NOT_FOUND"));
    }

    private byte[] createSamplePdf() {
        return pdfGenerator.generatePdf(new ReportCardPdfGenerator.ReportCardData(
                "Kampala Star Academy",
                "Kampala, UG",
                "Learn Manage Excel",
                "Grace Namukasa",
                "KSA-2026-0001",
                "Senior One",
                "2026-2027",
                "Term 1",
                new BigDecimal("92.0"),
                "A",
                "Passed",
                List.of(new ReportCardPdfGenerator.SubjectLine("Mathematics", new BigDecimal("92.00"), "A", "Distinction"))
        ));
    }
}
