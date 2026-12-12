package com.airlinemanager.fleet.config;

import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.fleet.*} (ADR 0011, ADR 0020).
 *
 * @param paymentTimeout a money request still unanswered after this long expires
 * @param worldUrl       base URL of world-service (runway categories)
 * @param delivery       {@code app.fleet.delivery.*}: real-time delivery per model category; a missing
 *                       key takes its default
 */
@ConfigurationProperties(prefix = "app.fleet")
public record FleetProperties(Duration paymentTimeout, String worldUrl, Delivery delivery) {

    public FleetProperties {
        if (paymentTimeout == null || paymentTimeout.isNegative() || paymentTimeout.isZero()) {
            throw new IllegalArgumentException("app.fleet.payment-timeout must be positive");
        }
        if (delivery == null) {
            delivery = new Delivery(null, null, null);
        }
    }

    /**
     * @param light  model category 1 to 4 (default 10 minutes)
     * @param medium category 5 to 7 (default 30 minutes)
     * @param heavy  category 8 to 10 (default 60 minutes)
     */
    public record Delivery(Duration light, Duration medium, Duration heavy) {

        public Delivery {
            light = orDefault(light, DeliveryTimes.DEFAULT.light(), "light");
            medium = orDefault(medium, DeliveryTimes.DEFAULT.medium(), "medium");
            heavy = orDefault(heavy, DeliveryTimes.DEFAULT.heavy(), "heavy");
        }

        public DeliveryTimes toDeliveryTimes() {
            return new DeliveryTimes(light, medium, heavy);
        }

        private static Duration orDefault(Duration value, Duration fallback, String key) {
            if (value == null) {
                return fallback;
            }
            if (value.isNegative()) {
                throw new IllegalArgumentException("app.fleet.delivery." + key + " must not be negative");
            }
            return value;
        }
    }
}
