package com.airlinemanager.network.application.port.out;

import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Iata;

import java.util.Optional;

/**
 * The World context's airports, seen through an anti-corruption layer. A remote query: never call
 * it inside a transaction that holds locks (ADR 0001).
 */
public interface AirportCatalogue {

    /**
     * @return the airport, or empty if the World context knows no such airport
     * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException if the lookup failed
     */
    Optional<AirportRef> findByIata(Iata iata);
}
