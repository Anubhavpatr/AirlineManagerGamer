package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.domaincore.RemoteCall;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.RunwayCategory;

import java.util.Optional;

/**
 * The World context's runway categories, seen through an anti-corruption layer. A remote query that
 * needs the caller's token: call it only inside a player's request and never inside a database
 * transaction (ADR 0019 rule R2; enforced by ArchUnit and at run time).
 */
@RemoteCall
public interface RunwayCategories {

    /**
     * @return the airport's runway category, or empty if the World context knows no such airport
     * @throws com.airlinemanager.fleet.domain.exception.AirportsUnavailableException if the lookup failed
     */
    Optional<RunwayCategory> categoryOf(Iata iata);
}
