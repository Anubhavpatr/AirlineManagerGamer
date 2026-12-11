package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.in.RequestAuditCommand;
import com.airlinemanager.network.application.port.in.RequestAuditUseCase;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.model.AirportMarket;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.Route;

/**
 * Finds the player's active hub at the origin and looks the destination up in the World context,
 * outside any transaction, then hands over to {@link AuditRequester}. The snapshots taken here are
 * what the result is computed from when the fee is confirmed (ADR 0015).
 */
public class RequestAuditService implements RequestAuditUseCase {

    private final HubRepository hubs;
    private final AirportCatalogue airports;
    private final AuditRequester requester;

    public RequestAuditService(HubRepository hubs, AirportCatalogue airports, AuditRequester requester) {
        this.hubs = hubs;
        this.airports = airports;
        this.requester = requester;
    }

    @Override
    public AuditView request(RequestAuditCommand command) {
        Route.requireDifferent(command.from(), command.to());
        Hub hub = hubs.findActiveByPlayerAndIata(command.playerId(), command.from())
                .orElseThrow(() -> new HubRequiredException(command.from()));
        AirportMarket destination = airports.findByIata(command.to())
                .orElseThrow(() -> new AirportNotFoundException(command.to())).market();
        return requester.request(command.playerId(), hub, destination);
    }
}
