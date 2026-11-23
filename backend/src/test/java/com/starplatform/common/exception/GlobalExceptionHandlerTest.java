package com.starplatform.common.exception;

import com.starplatform.common.web.RequestIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new TestErrorController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new RequestIdFilter())
                .build();
    }

    @Test
    void validationErrorsReturnFieldDetailsWith400() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"admissionNumber\":\"\",\"marks\":120}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void conflictExceptionReturns409() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_ADMISSION_NUMBER"))
                .andExpect(jsonPath("$.message").value("Admission number already exists"));
    }

    @Test
    void businessValidationExceptionReturns422() throws Exception {
        mockMvc.perform(get("/test/business-rule"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("MARKS_EXCEED_MAXIMUM"));
    }

    @Test
    void unexpectedExceptionNeverLeaksInternalSecrets() throws Exception {
        mockMvc.perform(get("/test/crash"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message", not(containsString("secret_db_password"))));
    }

    record SampleMarksRequest(
            @NotBlank(message = "Admission number is required") String admissionNumber,
            @Min(value = 0, message = "Marks cannot be negative")
            @Max(value = 100, message = "Marks cannot exceed 100") int marks
    ) {
    }

    @RestController
    static class TestErrorController {

        @PostMapping("/test/validate")
        String validate(@Valid @RequestBody SampleMarksRequest request) {
            return "ok";
        }

        @GetMapping("/test/conflict")
        String conflict() {
            throw new ConflictException("DUPLICATE_ADMISSION_NUMBER", "Admission number already exists");
        }

        @GetMapping("/test/business-rule")
        String businessRule() {
            throw new BusinessValidationException("MARKS_EXCEED_MAXIMUM", "Marks exceed maximum score");
        }

        @GetMapping("/test/crash")
        String crash() {
            throw new RuntimeException("jdbc:postgresql://secret_db_password@internal-host");
        }
    }
}
