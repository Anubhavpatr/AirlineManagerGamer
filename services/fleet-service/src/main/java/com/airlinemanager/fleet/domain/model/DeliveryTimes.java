package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;

/**
 * How long a paid aircraft takes to reach the player, by its model's runway category (ADR 0020).
 * Real time, also in a fast game world. Defaults: categories 1–4 ten minutes, 5–7 thirty minutes,
 * 8–10 an hour.
 *
 * @param light  categories 1 to 4
 * @param medium categories 5 to 7
 * @param heavy  categories 8 to 10
 */
public record DeliveryTimes(Duration light, Duration medium, Duration heavy) {

    public static final String INVALID = "fleet.invalid_delivery_times";

    public static final DeliveryTimes DEFAULT =
            new DeliveryTimes(Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(60));

    public DeliveryTimes {
        Preconditions.require(light != null && !light.isNegative(), INVALID, "light must not be negative");
        Preconditions.require(medium != null && !medium.isNegative(), INVALID, "medium must not be negative");
        Preconditions.require(heavy != null && !heavy.isNegative(), INVALID, "heavy must not be negative");
    }

    public Duration durationFor(RunwayCategory category) {
        Preconditions.requireNonNull(category, INVALID, "category is required");
        if (category.value() <= 4) {
            return light;
        }
        return category.value() <= 7 ? medium : heavy;
    }
}
