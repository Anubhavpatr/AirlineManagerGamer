package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.domaincore.RemoteCall;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Iata;

import java.util.Optional;

/**
 * The World context's airports, through an anti-corruption layer. A remote query: never call it inside
 * a database transaction (ADR 0019 rule R2; enforced by ArchUnit and at run time). Used only by the
 * audit request, on the player's request thread.
 */
@RemoteCall
public interface AirportCatalogue {

    /**
     * @return the airport, or empty if the World context knows no such airport
     * @throws com.airlinemanager.operations.domain.exception.AirportsUnavailableException if the lookup failed
     */
    Optional<AirportSnapshot> findByIata(Iata iata);
}
