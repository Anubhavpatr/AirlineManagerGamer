package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What a route from a hub costs right now (ADR 0015).
 *
 * @param grossPrice          price before the discount, whole CASH units
 * @param discountPercent     0..100, taken off the gross price
 * @param price               what the player pays: {@code gross − floor(gross × discount / 100)}
 * @param routesOpenedAtHub   routes opened at the hub so far ({@code n})
 * @param nextDiscountPercent the discount of the route after this one
 */
public record RouteQuote(long distanceKm, Money grossPrice, int discountPercent, Money price, int routesOpenedAtHub,
                         int nextDiscountPercent) {

    private static final String INVALID = "network.invalid_route_quote";

    public RouteQuote {
        Preconditions.require(distanceKm >= 0, INVALID, "Distance must not be negative");
        Preconditions.requireNonNull(grossPrice, INVALID, "Gross price is required");
        Preconditions.requireNonNull(price, INVALID, "Price is required");
        Preconditions.require(discountPercent >= 0 && discountPercent <= 100, INVALID, "Discount must be 0..100");
        Preconditions.require(nextDiscountPercent >= 0 && nextDiscountPercent <= 100, INVALID,
                "Next discount must be 0..100");
        Preconditions.require(price.amount() <= grossPrice.amount(), INVALID, "Price must not exceed the gross price");
        Preconditions.require(routesOpenedAtHub >= 0, INVALID, "Routes opened must not be negative");
    }
}
