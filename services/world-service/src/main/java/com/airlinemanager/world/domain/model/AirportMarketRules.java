package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** The rules that turn an airport's yearly passengers into traffic stars and tax per flight (ADR 0014). */
public record AirportMarketRules(TrafficStarsRule trafficStars, TaxPerFlightRule taxPerFlight) {

    public static final String INVALID = "world.invalid_market_rules";
    public static final AirportMarketRules DEFAULT =
            new AirportMarketRules(TrafficStarsRule.DEFAULT, TaxPerFlightRule.DEFAULT);

    public AirportMarketRules {
        Preconditions.requireNonNull(trafficStars, INVALID, "Traffic stars rule is required");
        Preconditions.requireNonNull(taxPerFlight, INVALID, "Tax per flight rule is required");
    }

    public TrafficStars trafficStarsOf(Airport airport) {
        return trafficStars.starsFor(airport.annualPassengers());
    }

    public TaxPerFlight taxPerFlightOf(Airport airport) {
        return taxPerFlight.taxFor(airport.annualPassengers());
    }
}
