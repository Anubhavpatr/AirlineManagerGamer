package com.airlinemanager.network.application.port.out;

import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.Iata;

import java.util.Optional;

/**
 * The World context's airports, seen through an anti-corruption layer. A remote query: never call
 * it inside a transaction that holds locks (ADR 0001).
 */
public interface AirportCatalogue {

    /**
     * @return the airport with its market data (ADR 0015), or empty if the World context knows no such airport
     * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException if the lookup failed
     */
    Optional<AirportProfile> findByIata(Iata iata);
}
