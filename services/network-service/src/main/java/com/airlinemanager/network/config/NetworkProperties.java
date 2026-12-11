package com.airlinemanager.network.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * {@code app.network.*} (ADR 0008, ADR 0015). Every game-design number lives here; the domain value
 * objects built from them reject bad values, so the service fails at startup.
 *
 * @param pricing           gross route price = {@code base + perKm × distanceKm} CASH
 * @param discount          route discount = {@code max(minPercent, round(startPercent × decay^n))}
 * @param minimumDistanceKm shorter routes are refused ({@code network.too_close})
 * @param hubs              hub price
 * @param audits            audit fee
 * @param demand            weekly demand shown by an audit
 * @param paymentTimeout    anything still waiting for payment after this long is cancelled
 * @param worldUrl          base URL of world-service (airport lookups)
 */
@ConfigurationProperties(prefix = "app.network")
public record NetworkProperties(Pricing pricing, Discount discount, long minimumDistanceKm, Hubs hubs, Audits audits,
                                Demand demand, Duration paymentTimeout, String worldUrl) {

    public record Pricing(long base, long perKm) {
    }

    public record Discount(int startPercent, BigDecimal decay, int minPercent) {
    }

    public record Hubs(HubPricing pricing) {

        /** {@code (base + perPassenger × annualPassengers) × (1 + perOwnedHub × hubsOwned)}; the first hub is free. */
        public record HubPricing(long base, BigDecimal perPassenger, BigDecimal perOwnedHub) {
        }
    }

    /** Fee = {@code costPerStar × trafficStars(destination)}. */
    public record Audits(long costPerStar) {
    }

    /** {@code weeklyFactor × sqrt(paxA × paxB) / (km / 1000 + 1)}, split over the classes in percent. */
    public record Demand(double weeklyFactor, int economyPercent, int businessPercent, int firstPercent) {
    }
}
