package com.airlinemanager.world.application.port.out;

import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Iata;

import java.util.List;
import java.util.Optional;

/** Read-only access to the airport reference data. */
public interface AirportRepository {

    Optional<Airport> findByIata(Iata iata);

    /** Every airport, ordered by IATA code. */
    List<Airport> findAll();

    /** Airports whose name, city or IATA code contains {@code text}, case-insensitive, ordered by IATA code. */
    List<Airport> search(String text);
}
