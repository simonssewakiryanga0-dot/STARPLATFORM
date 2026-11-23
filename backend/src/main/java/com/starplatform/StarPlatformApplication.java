package com.starplatform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the centralized STAR PLATFORM Spring Boot backend.
 * Serves the Responsive Web Application, JavaFX Desktop Application,
 * and future React Native Mobile Applications through /api/v1.
 */
@SpringBootApplication
public class StarPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(StarPlatformApplication.class, args);
    }
}
