package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Iata;

public interface GetAirportQuery {

    /** @throws com.airlinemanager.world.domain.exception.AirportNotFoundException */
    Airport getAirport(Iata iata);
}
