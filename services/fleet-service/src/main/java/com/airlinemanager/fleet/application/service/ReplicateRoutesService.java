package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RouteClosedFact;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.RouteStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public class ReplicateRoutesService implements ReplicateRoutesUseCase {

    private final RouteReplica replica;
    private final ProcessedEvents processedEvents;

    public ReplicateRoutesService(RouteReplica replica, ProcessedEvents processedEvents) {
        this.replica = replica;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome routeOpened(RouteOpenedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (replica.findByIdForUpdate(f.routeId()).isPresent()) {
            return Outcome.NO_CHANGE; // known, or closed before we saw it open
        }
        replica.save(OwnedRoute.opened(f.routeId(), f.playerId(), f.from(), f.to(), f.distanceKm()));
        return Outcome.APPLIED;
    }

    @Override
    @Transactional
    public Outcome routeClosed(RouteClosedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<OwnedRoute> known = replica.findByIdForUpdate(f.routeId());
        if (known.isEmpty()) {
            replica.save(OwnedRoute.tombstone(f.routeId(), f.playerId()));
            return Outcome.APPLIED;
        }
        if (known.get().status() == RouteStatus.CLOSED) {
            return Outcome.NO_CHANGE;
        }
        replica.save(known.get().closed());
        return Outcome.APPLIED;
    }
}
