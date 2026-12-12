package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.MarketSize;
import com.airlinemanager.world.domain.model.TaxPerFlight;
import com.airlinemanager.world.domain.model.TrafficStars;

import java.util.Objects;

/**
 * An airport with its market figures derived by the configured {@link AirportMarketRules}
 * (ADR 0014; {@code marketSize} ADR 0023).
 */
public record AirportView(Airport airport, TrafficStars trafficStars, TaxPerFlight taxPerFlight,
                          MarketSize marketSize) {

    public AirportView {
        Objects.requireNonNull(airport, "airport");
        Objects.requireNonNull(trafficStars, "trafficStars");
        Objects.requireNonNull(taxPerFlight, "taxPerFlight");
        Objects.requireNonNull(marketSize, "marketSize");
    }

    public static AirportView of(Airport airport, AirportMarketRules rules) {
        return new AirportView(airport, rules.trafficStarsOf(airport), rules.taxPerFlightOf(airport),
                rules.marketSizeOf(airport));
    }
}
