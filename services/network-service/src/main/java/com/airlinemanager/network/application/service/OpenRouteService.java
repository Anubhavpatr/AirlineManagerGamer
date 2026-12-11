package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.Route;

/**
 * Finds the player's active hub at the origin and looks the destination up in the World context,
 * outside any transaction (no remote call while holding a lock, ADR 0001), then hands over to
 * {@link RouteRequester} for the transactional part. The origin's snapshot is the hub's.
 */
public class OpenRouteService implements OpenRouteUseCase {

    private final HubRepository hubs;
    private final AirportCatalogue airports;
    private final RouteRequester requester;

    public OpenRouteService(HubRepository hubs, AirportCatalogue airports, RouteRequester requester) {
        this.hubs = hubs;
        this.airports = airports;
        this.requester = requester;
    }

    @Override
    public RouteView open(OpenRouteCommand command) {
        Route.requireDifferent(command.from(), command.to()); // fail before any lookup
        Hub hub = hubs.findActiveByPlayerAndIata(command.playerId(), command.from())
                .orElseThrow(() -> new HubRequiredException(command.from()));
        AirportRef destination = airports.findByIata(command.to())
                .orElseThrow(() -> new AirportNotFoundException(command.to())).ref();
        return requester.request(command.playerId(), hub, destination);
    }
}
