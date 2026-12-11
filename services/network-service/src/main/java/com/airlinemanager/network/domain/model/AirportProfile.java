package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * An airport as the World context describes it, seen through the anti-corruption layer: its
 * {@link AirportMarket} numbers plus the names shown to the player. A hub keeps this snapshot.
 *
 * @param countryName optional (not used by any rule)
 * @param continent   optional, {@code AF AS EU NA SA OC} (not used by any rule)
 */
public record AirportProfile(AirportMarket market, String name, String city, String countryCode,
                             String countryName, String continent) {

    public AirportProfile {
        Preconditions.requireNonNull(market, AirportMarket.INVALID, "Airport market data is required");
        Preconditions.require(name != null && !name.isBlank(), AirportMarket.INVALID, "Airport name is required");
        Preconditions.require(city != null && !city.isBlank(), AirportMarket.INVALID, "City is required");
        Preconditions.require(countryCode != null && countryCode.matches("[A-Z]{2}"), AirportMarket.INVALID,
                "Country code must be two letters A-Z");
    }

    public Iata iata() {
        return market.iata();
    }

    public AirportRef ref() {
        return market.airport();
    }
}
