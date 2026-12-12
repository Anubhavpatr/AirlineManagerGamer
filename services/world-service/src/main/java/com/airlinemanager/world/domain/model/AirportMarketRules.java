package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The rules that turn an airport's yearly passengers into traffic stars and tax per flight
 * (ADR 0014) and, since round 7, a market size (ADR 0023).
 */
public record AirportMarketRules(TrafficStarsRule trafficStars, TaxPerFlightRule taxPerFlight,
                                 MarketSizeRule marketSize) {

    public static final String INVALID = "world.invalid_market_rules";
    public static final AirportMarketRules DEFAULT =
            new AirportMarketRules(TrafficStarsRule.DEFAULT, TaxPerFlightRule.DEFAULT, MarketSizeRule.DEFAULT);

    public AirportMarketRules {
        Preconditions.requireNonNull(trafficStars, INVALID, "Traffic stars rule is required");
        Preconditions.requireNonNull(taxPerFlight, INVALID, "Tax per flight rule is required");
        Preconditions.requireNonNull(marketSize, INVALID, "Market size rule is required");
    }

    /** The ADR 0014 rules with the default market size rule. */
    public AirportMarketRules(TrafficStarsRule trafficStars, TaxPerFlightRule taxPerFlight) {
        this(trafficStars, taxPerFlight, MarketSizeRule.DEFAULT);
    }

    public TrafficStars trafficStarsOf(Airport airport) {
        return trafficStars.starsFor(airport.annualPassengers());
    }

    public TaxPerFlight taxPerFlightOf(Airport airport) {
        return taxPerFlight.taxFor(airport.annualPassengers());
    }

    public MarketSize marketSizeOf(Airport airport) {
        return marketSize.sizeFor(airport.annualPassengers());
    }
}
