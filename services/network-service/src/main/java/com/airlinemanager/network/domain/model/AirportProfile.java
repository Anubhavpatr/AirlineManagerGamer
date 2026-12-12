package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * An airport as the World context describes it, seen through the anti-corruption layer: its
 * {@link AirportMarket} numbers plus the names shown to the player. A hub keeps this snapshot.
 *
 * @param countryName optional (not used by any rule)
 * @param continent   optional, {@code AF AS EU NA SA OC} (not used by any rule)
 * @param marketSize  optional, 1..10 (ADR 0023): {@code null} if World did not send it, and in hub
 *                    and audit snapshots, which do not store it. Carried onto new routes only.
 */
public record AirportProfile(AirportMarket market, String name, String city, String countryCode,
                             String countryName, String continent, MarketSize marketSize) {

    public AirportProfile {
        Preconditions.requireNonNull(market, AirportMarket.INVALID, "Airport market data is required");
        Preconditions.require(name != null && !name.isBlank(), AirportMarket.INVALID, "Airport name is required");
        Preconditions.require(city != null && !city.isBlank(), AirportMarket.INVALID, "City is required");
        Preconditions.require(countryCode != null && countryCode.matches("[A-Z]{2}"), AirportMarket.INVALID,
                "Country code must be two letters A-Z");
    }

    /** A profile without a market size (hub and audit snapshots, ADR 0015). */
    public AirportProfile(AirportMarket market, String name, String city, String countryCode,
                          String countryName, String continent) {
        this(market, name, city, countryCode, countryName, continent, null);
    }

    public Iata iata() {
        return market.iata();
    }

    public AirportRef ref() {
        return market.airport();
    }
}
