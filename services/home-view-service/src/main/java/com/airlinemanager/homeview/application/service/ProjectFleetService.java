package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.FleetEventFact;
import com.airlinemanager.homeview.application.port.in.ProjectFleetUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.HomeFleetRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Function;

/**
 * Inbox check first (a duplicate never changes a counter and never locks), then lock the player's
 * counters, load or start at zero, apply, save. A clamped change is saved and reported as
 * {@link ProjectionOutcome#CLAMPED} so the listener logs a warning.
 */
public class ProjectFleetService implements ProjectFleetUseCase {

    private final HomeFleetRepository fleets;
    private final ProcessedEvents processedEvents;

    public ProjectFleetService(HomeFleetRepository fleets, ProcessedEvents processedEvents) {
        this.fleets = fleets;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public ProjectionOutcome aircraftDeliveryScheduled(FleetEventFact f) {
        return project(f, fleet -> fleet.aircraftDeliveryScheduled(f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome aircraftDelivered(FleetEventFact f) {
        return project(f, fleet -> fleet.aircraftDelivered(f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome aircraftSold(FleetEventFact f) {
        return project(f, fleet -> fleet.aircraftSold(f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome aircraftAssigned(FleetEventFact f) {
        return project(f, fleet -> fleet.aircraftAssigned(f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome aircraftUnassigned(FleetEventFact f) {
        return project(f, fleet -> fleet.aircraftUnassigned(f.occurredAt()));
    }

    private ProjectionOutcome project(FleetEventFact f, Function<HomeFleet, HomeFleet.Change> apply) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        fleets.lockForProjection(f.playerId());
        HomeFleet fleet = fleets.findById(f.playerId()).orElseGet(() -> HomeFleet.empty(f.playerId()));
        HomeFleet.Change change = apply.apply(fleet);
        fleets.save(fleet);
        return change == HomeFleet.Change.CLAMPED ? ProjectionOutcome.CLAMPED : ProjectionOutcome.APPLIED;
    }
}
