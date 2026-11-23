package com.starplatform.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Enables automatic population of @CreatedDate and @LastModifiedDate audit columns.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
