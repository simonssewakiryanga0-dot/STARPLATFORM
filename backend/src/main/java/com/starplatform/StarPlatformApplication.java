package com.starplatform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Entry point for the centralized STAR PLATFORM Spring Boot backend.
 * Serves the Responsive Web Application, JavaFX Desktop Application,
 * and future React Native Mobile Applications through /api/v1.
 *
 * Transaction management runs at order = 1 so every @Transactional boundary
 * opens BEFORE RlsTransactionAspect (order = 10) sets PostgreSQL RLS session
 * variables.
 */
@SpringBootApplication
@EnableTransactionManagement(order = 1)
public class StarPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(StarPlatformApplication.class, args);
    }
}
