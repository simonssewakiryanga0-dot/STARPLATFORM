package com.starplatform.modules.students;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.modules.students.controller.StudentController;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.service.StudentService;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StudentController.class)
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
class SchoolAdminIsolationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @MockitoBean private StudentService studentService;

    @Test
    void studentCannotRegisterAnotherStudent() throws Exception {
        String studentToken = jwtService.generateAccessToken(new StarPrincipal(
                UUID.randomUUID(), "grace@ttjs.ac.ug", "Grace", "Nankinga",
                UUID.randomUUID(), false, List.of("STUDENT"), List.of("library.read"), UUID.randomUUID()
        ));

        mockMvc.perform(post("/api/v1/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Daniel\",\"lastName\":\"Kato\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void schoolAdminCanRegisterStudentInOwnSchoolOnly() throws Exception {
        UUID schoolAId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        String schoolAdminToken = jwtService.generateAccessToken(new StarPrincipal(
                adminId, "admin@ttjs.ac.ug", "School", "Admin",
                schoolAId, false, List.of("SCHOOL_ADMIN"), List.of("student.create", "student.read"), UUID.randomUUID()
        ));

        StudentDto dto = new StudentDto(
                UUID.randomUUID(), "TTJS-2026-0001", "Daniel", null, "Kato",
                null, "Male", null, null, null, null, null, null, null,
                LocalDate.now(), "ACTIVE", null, Instant.now()
        );
        when(studentService.registerStudent(eq(schoolAId), any(), eq(adminId))).thenReturn(dto);

        mockMvc.perform(post("/api/v1/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + schoolAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Daniel\",\"lastName\":\"Kato\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.admissionNumber").value("TTJS-2026-0001"));
    }
}
