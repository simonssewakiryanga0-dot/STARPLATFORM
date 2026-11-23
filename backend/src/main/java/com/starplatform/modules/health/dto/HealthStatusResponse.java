package com.starplatform.modules.health.dto;

import java.time.Instant;

/**
 * Public system health summary DTO returned by GET /api/v1/health.
 * Intentionally excludes sensitive infrastructure details (DB passwords, internal hostnames).
 */
public record HealthStatusResponse(
        String platform,
        String slogan,
        String version,
        String status,
        Instant serverTime
) {
}
