package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteMarketSizes;

/**
 * Finds the player's active hub at the origin and looks the destination up in the World context,
 * outside any transaction (no remote call while holding a lock, ADR 0001), then hands over to
 * {@link RouteRequester} for the transactional part. The origin's snapshot is the hub's.
 *
 * <p>Since round 7 (ADR 0023) the origin is looked up too, also before the transaction, only for its
 * market size: hub snapshots do not store one. Both lookups are cached by the ACL. An origin World no
 * longer knows gives an unknown size, not an error; an unreachable World is
 * {@code network.airports_unavailable}, as for the destination.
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
        AirportProfile destination = airports.findByIata(command.to())
                .orElseThrow(() -> new AirportNotFoundException(command.to()));
        AirportProfile origin = airports.findByIata(hub.iata()).orElse(null);
        return requester.request(command.playerId(), hub, destination.ref(),
                RouteMarketSizes.of(origin, destination));
    }
}
