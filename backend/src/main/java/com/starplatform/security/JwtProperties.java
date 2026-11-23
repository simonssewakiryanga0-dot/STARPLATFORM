package com.starplatform.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Externalized JWT configuration properties loaded from application.yml / environment variables.
 */
@Component
@ConfigurationProperties(prefix = "star.jwt")
public class JwtProperties {

    private String secret;
    private String issuer = "star-platform";
    private long accessExpirationSeconds = 900L;
    private long refreshExpirationSeconds = 604800L;

    public String getSecret() { return secret; }
    public void setSecret(String secret) { this.secret = secret; }

    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }

    public long getAccessExpirationSeconds() { return accessExpirationSeconds; }
    public void setAccessExpirationSeconds(long accessExpirationSeconds) { this.accessExpirationSeconds = accessExpirationSeconds; }

    public long getRefreshExpirationSeconds() { return refreshExpirationSeconds; }
    public void setRefreshExpirationSeconds(long refreshExpirationSeconds) { this.refreshExpirationSeconds = refreshExpirationSeconds; }
}
