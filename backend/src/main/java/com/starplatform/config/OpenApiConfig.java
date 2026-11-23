package com.starplatform.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 / Swagger UI configuration matching STAR-API-001.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_AUTH = "BearerAuth";

    @Bean
    public OpenAPI starPlatformOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("STAR PLATFORM REST API")
                        .version("1.0.0")
                        .description("Centralized Multi-Institution Education Management & Digital Learning API (STAR-API-001)")
                        .contact(new Contact()
                                .name("STAR PLATFORM Engineering Team")
                                .email("support@starplatform.ug")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .name(BEARER_AUTH)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Supply a valid JWT access token obtained from POST /api/v1/auth/login")));
    }
}
