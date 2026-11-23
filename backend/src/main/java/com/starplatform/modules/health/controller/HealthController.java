package com.starplatform.modules.health.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.health.dto.HealthStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Basic Phase 1 foundation health-check controller verifying API startup,
 * standardized ApiResponse envelope, and request tracing.
 */
@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "System Health", description = "Foundation health and service availability checks")
public class HealthController {

    private final String applicationVersion;

    public HealthController(@Value("${star.platform.version:1.0.0}") String applicationVersion) {
        this.applicationVersion = applicationVersion;
    }

    @GetMapping
    @Operation(summary = "Check API health", description = "Returns basic operational status of STAR PLATFORM API")
    public ResponseEntity<ApiResponse<HealthStatusResponse>> health() {
        HealthStatusResponse payload = new HealthStatusResponse(
                "STAR PLATFORM",
                "Learn • Manage • Excel",
                applicationVersion,
                "UP",
                Instant.now()
        );
        return ResponseEntity.ok(ApiResponse.ok("STAR PLATFORM API is operational", payload));
    }
}
