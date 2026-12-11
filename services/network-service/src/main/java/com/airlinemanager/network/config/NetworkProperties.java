package com.airlinemanager.network.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.network.*} (ADR 0008).
 *
 * @param pricing        opening cost = {@code base + perKm × distanceKm} CASH
 * @param paymentTimeout a route still waiting for payment after this long is cancelled
 * @param worldUrl       base URL of world-service (airport lookups)
 */
@ConfigurationProperties(prefix = "app.network")
public record NetworkProperties(Pricing pricing, Duration paymentTimeout, String worldUrl) {

    public record Pricing(long base, long perKm) {
    }
}
