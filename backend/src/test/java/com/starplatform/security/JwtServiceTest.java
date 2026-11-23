package com.starplatform.security;

import com.starplatform.common.exception.UnauthorizedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties();
        props.setSecret("TEST_ONLY_SECRET_KEY_AT_LEAST_32_BYTES_LONG_FOR_STAR_PLATFORM_2026");
        props.setIssuer("star-platform");
        props.setAccessExpirationSeconds(900);
        props.setRefreshExpirationSeconds(604800);
        jwtService = new JwtService(props);
    }

    @Test
    void generatesAndParsesValidAccessTokenWithAllClaims() {
        UUID userId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        StarPrincipal original = new StarPrincipal(
                userId,
                "admin@ttjuniorschool.ac.ug",
                "Robert",
                "Martin",
                institutionId,
                false,
                List.of("SCHOOL_ADMIN"),
                List.of("student.create", "marks.approve"),
                sessionId
        );

        String token = jwtService.generateAccessToken(original);
        StarPrincipal parsed = jwtService.parseAccessToken(token);

        assertThat(parsed.userId()).isEqualTo(userId);
        assertThat(parsed.email()).isEqualTo("admin@ttjuniorschool.ac.ug");
        assertThat(parsed.institutionId()).isEqualTo(institutionId);
        assertThat(parsed.superAdmin()).isFalse();
        assertThat(parsed.roles()).containsExactly("SCHOOL_ADMIN");
        assertThat(parsed.permissions()).containsExactly("student.create", "marks.approve");
        assertThat(parsed.sessionId()).isEqualTo(sessionId);
    }

    @Test
    void rejectsTamperedToken() {
        StarPrincipal principal = new StarPrincipal(
                UUID.randomUUID(), "user@school.ug", "Grace", "Nankinga",
                UUID.randomUUID(), false, List.of("STUDENT"), List.of("library.read"), UUID.randomUUID()
        );

        String token = jwtService.generateAccessToken(principal);
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        assertThatThrownBy(() -> jwtService.parseAccessToken(tampered))
                .isInstanceOf(UnauthorizedException.class);
    }
}
