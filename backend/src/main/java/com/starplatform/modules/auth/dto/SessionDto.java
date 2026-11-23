package com.starplatform.modules.auth.dto;

import com.starplatform.modules.auth.entity.UserSession;

import java.time.Instant;
import java.util.UUID;

public record SessionDto(
        UUID id,
        String clientType,
        String deviceName,
        String ipAddress,
        Instant createdAt,
        Instant expiresAt,
        boolean currentSession
) {

    public static SessionDto from(UserSession session, UUID currentSessionId) {
        return new SessionDto(
                session.getId(),
                session.getClientType().name(),
                session.getDeviceName(),
                session.getIpAddress(),
                session.getCreatedAt(),
                session.getExpiresAt(),
                session.getId().equals(currentSessionId)
        );
    }
}
