package com.airlinemanager.network.domain.model;

import java.util.Optional;

/**
 * The market sizes of a route's two airports when the route was requested (ADR 0023). Each one is
 * {@code null} when unknown: routes requested before round 7, or an older World that did not send
 * the size. Operations treats a missing size as 5.
 */
public record RouteMarketSizes(MarketSize from, MarketSize to) {

    public static final RouteMarketSizes UNKNOWN = new RouteMarketSizes(null, null);

    public static RouteMarketSizes of(AirportProfile origin, AirportProfile destination) {
        return new RouteMarketSizes(origin == null ? null : origin.marketSize(),
                destination == null ? null : destination.marketSize());
    }

    public Optional<MarketSize> fromSize() {
        return Optional.ofNullable(from);
    }

    public Optional<MarketSize> toSize() {
        return Optional.ofNullable(to);
    }
}
