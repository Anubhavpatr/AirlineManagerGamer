package com.airlinemanager.fleet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.fleet.*} (ADR 0011).
 *
 * @param paymentTimeout a money request still unanswered after this long expires
 * @param worldUrl       base URL of world-service (runway categories)
 */
@ConfigurationProperties(prefix = "app.fleet")
public record FleetProperties(Duration paymentTimeout, String worldUrl) {

    public FleetProperties {
        if (paymentTimeout == null || paymentTimeout.isNegative() || paymentTimeout.isZero()) {
            throw new IllegalArgumentException("app.fleet.payment-timeout must be positive");
        }
    }
}
