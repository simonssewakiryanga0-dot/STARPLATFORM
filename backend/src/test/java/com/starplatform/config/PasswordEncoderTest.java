package com.starplatform.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordEncoderTest {

    @Test
    void passwordEncoderProducesStrongSaltedBcryptHashes() {
        SecurityConfig securityConfig = new SecurityConfig(new CorsProperties(), new ObjectMapper(), null);
        PasswordEncoder encoder = securityConfig.passwordEncoder();

        String rawPassword = "StarPlatform#2026!Secure";
        String firstHash = encoder.encode(rawPassword);
        String secondHash = encoder.encode(rawPassword);

        assertThat(firstHash)
                .isNotEqualTo(rawPassword)
                .startsWith("$2a$12$");
        assertThat(firstHash).isNotEqualTo(secondHash);
        assertThat(encoder.matches(rawPassword, firstHash)).isTrue();
        assertThat(encoder.matches("wrong-password", firstHash)).isFalse();
    }
}
