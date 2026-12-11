package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Route;

/**
 * Looks up both airports in the World context first, outside any transaction (no remote call while
 * holding a lock, ADR 0001), then hands over to {@link RouteRequester} for the transactional part.
 */
public class OpenRouteService implements OpenRouteUseCase {

    private final AirportCatalogue airports;
    private final RouteRequester requester;

    public OpenRouteService(AirportCatalogue airports, RouteRequester requester) {
        this.airports = airports;
        this.requester = requester;
    }

    @Override
    public RouteView open(OpenRouteCommand command) {
        Route.requireDifferent(command.from(), command.to()); // fail before any remote call
        AirportRef origin = lookUp(command.from());
        AirportRef destination = lookUp(command.to());
        return requester.request(command.playerId(), origin, destination);
    }

    private AirportRef lookUp(Iata iata) {
        return airports.findByIata(iata).orElseThrow(() -> new AirportNotFoundException(iata));
    }
}
