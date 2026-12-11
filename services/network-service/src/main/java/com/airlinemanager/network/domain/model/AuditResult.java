package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What a paid audit reveals about a route (ADR 0015), a snapshot taken when the fee was confirmed.
 *
 * @param routeCategory the lower of the two airports' runway categories
 * @param trafficStars  the destination's
 * @param taxPerFlight  the destination's, whole CASH units
 * @param demand        passengers per game week, each way
 * @param quote         the route quote at the time of the audit
 */
public record AuditResult(long distanceKm, int routeCategory, int trafficStars, long taxPerFlight, WeeklyDemand demand,
                          RouteQuote quote) {

    private static final String INVALID = "network.invalid_audit_result";

    public AuditResult {
        Preconditions.require(distanceKm >= 0, INVALID, "Distance must not be negative");
        Preconditions.require(routeCategory >= 1 && routeCategory <= 10, INVALID, "Route category must be 1..10");
        Preconditions.require(trafficStars >= 1 && trafficStars <= 5, INVALID, "Traffic stars must be 1..5");
        Preconditions.require(taxPerFlight >= 0, INVALID, "Tax per flight must not be negative");
        Preconditions.requireNonNull(demand, INVALID, "Demand is required");
        Preconditions.requireNonNull(quote, INVALID, "Quote is required");
    }

    /** The route category: aircraft need at least their own category at both ends (ADR 0011). */
    public static int routeCategory(AirportMarket a, AirportMarket b) {
        return Math.min(a.runwayCategory(), b.runwayCategory());
    }

    public static AuditResult compute(AirportMarket origin, AirportMarket destination, long distanceKm,
                                      DemandEstimator estimator, RouteQuote quote) {
        return new AuditResult(distanceKm, routeCategory(origin, destination), destination.trafficStars(),
                destination.taxPerFlight(), estimator.estimate(origin, destination, distanceKm), quote);
    }
}
