package com.airlinemanager.progression.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Verification settings for access tokens issued by auth-service (HS256, shared secret). */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, String issuer) {
}
