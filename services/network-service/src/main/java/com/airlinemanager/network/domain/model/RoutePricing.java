package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.network.domain.exception.TooCloseException;

/**
 * Route prices from a hub (ADR 0015): the gross price ({@link PricingRule}, ADR 0008) minus the
 * hub's {@link DiscountCurve}, and the minimum route distance.
 */
public record RoutePricing(PricingRule gross, DiscountCurve discount, long minimumDistanceKm) {

    public static final String INVALID = "network.invalid_route_pricing";

    public RoutePricing {
        Preconditions.requireNonNull(gross, INVALID, "Gross pricing rule is required");
        Preconditions.requireNonNull(discount, INVALID, "Discount curve is required");
        Preconditions.require(minimumDistanceKm >= 0, INVALID, "Minimum distance must not be negative");
    }

    /** @throws TooCloseException if {@code distanceKm} is under the minimum */
    public void requireFarEnough(Iata from, Iata to, long distanceKm) {
        if (distanceKm < minimumDistanceKm) {
            throw new TooCloseException(from, to, distanceKm, minimumDistanceKm);
        }
    }

    /** The quote for the route after {@code routesOpenedAtHub} routes at its hub. Does not check the distance. */
    public RouteQuote quote(long distanceKm, int routesOpenedAtHub) {
        Money grossPrice = gross.openingCost(distanceKm);
        int percent = discount.percentFor(routesOpenedAtHub);
        long discountAmount = Math.multiplyExact(grossPrice.amount(), percent) / 100; // floor: player pays the fraction
        Money price = Money.cash(grossPrice.amount() - discountAmount);
        return new RouteQuote(distanceKm, grossPrice, percent, price, routesOpenedAtHub,
                discount.percentFor(routesOpenedAtHub + 1));
    }
}
