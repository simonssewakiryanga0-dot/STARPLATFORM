package com.starplatform.security;

import com.starplatform.common.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Issues and verifies signed JWT access tokens for STAR PLATFORM clients
 * (Web, JavaFX Desktop, and future React Native Mobile).
 */
@Service
public class JwtService {

    private final JwtProperties properties;
    private final SecretKey signingKey;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        byte[] keyBytes = properties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("star.jwt.secret must be at least 32 bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateAccessToken(StarPrincipal principal) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(properties.getAccessExpirationSeconds());

        var builder = Jwts.builder()
                .issuer(properties.getIssuer())
                .subject(principal.userId().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim("email", principal.email())
                .claim("firstName", principal.firstName())
                .claim("lastName", principal.lastName())
                .claim("superAdmin", principal.superAdmin())
                .claim("roles", principal.roles())
                .claim("permissions", principal.permissions());

        if (principal.institutionId() != null) {
            builder.claim("institutionId", principal.institutionId().toString());
        }
        if (principal.sessionId() != null) {
            builder.claim("sessionId", principal.sessionId().toString());
        }

        return builder.signWith(signingKey).compact();
    }

    public StarPrincipal parseAccessToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get("email", String.class);
            String firstName = claims.get("firstName", String.class);
            String lastName = claims.get("lastName", String.class);
            boolean superAdmin = Boolean.TRUE.equals(claims.get("superAdmin", Boolean.class));

            String institutionIdRaw = claims.get("institutionId", String.class);
            UUID institutionId = institutionIdRaw != null ? UUID.fromString(institutionIdRaw) : null;

            String sessionIdRaw = claims.get("sessionId", String.class);
            UUID sessionId = sessionIdRaw != null ? UUID.fromString(sessionIdRaw) : null;

            List<String> roles = extractStringList(claims.get("roles"));
            List<String> permissions = extractStringList(claims.get("permissions"));

            return new StarPrincipal(
                    userId,
                    email,
                    firstName,
                    lastName,
                    institutionId,
                    superAdmin,
                    roles,
                    permissions,
                    sessionId
            );
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid or expired authentication token");
        }
    }

    public long getAccessExpirationSeconds() {
        return properties.getAccessExpirationSeconds();
    }

    public long getRefreshExpirationSeconds() {
        return properties.getRefreshExpirationSeconds();
    }

    private List<String> extractStringList(Object raw) {
        if (raw instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
