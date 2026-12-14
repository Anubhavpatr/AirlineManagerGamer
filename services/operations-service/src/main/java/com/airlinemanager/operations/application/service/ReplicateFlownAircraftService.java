package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.domain.model.FlownSegment;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Flown-aircraft segments from {@code fleet.AircraftAssigned} / {@code AircraftUnassigned}. Each event
 * is placed in game time at its {@code occurredAt} with the cached game clock; a reschedule (Unassigned
 * then Assigned 1 µs later) therefore splits the day exactly at the change.
 *
 * <p>Lock order: advisory xact lock {@code operations.aircraft:<aircraftId>} (the aircraft's lock),
 * then its open segment row ({@code PESSIMISTIC_WRITE}). Backstop: one open segment per aircraft
 * ({@code ux_flown_aircraft_open}).
 */
public class ReplicateFlownAircraftService implements ReplicateFlownAircraftUseCase {

    private final FlownAircraftReplica replica;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateFlownAircraftService(FlownAircraftReplica replica, GameClockRepository clocks,
                                         ProcessedEvents processedEvents) {
        this.replica = replica;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome aircraftAssigned(AircraftAssignedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        replica.lockAircraft(f.aircraftId());
        boolean closed = closeOpen(f.aircraftId(), gameAt);
        if (f.supply() == null) {
            return Outcome.SKIPPED_INCOMPLETE;
        }
        AircraftAssignedFact.Supply s = f.supply();
        replica.save(FlownSegment.open(f.aircraftId(), f.routeId(), f.playerId(), s.seats(), s.cabinUnits(),
                s.cruiseKmh(), s.distanceKm(), s.departures(), gameAt, s.roundTripMinutes()));
        return closed ? Outcome.REOPENED : Outcome.OPENED;
    }

    @Override
    @Transactional
    public Outcome aircraftUnassigned(AircraftUnassignedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        replica.lockAircraft(f.aircraftId());
        return closeOpen(f.aircraftId(), gameAt) ? Outcome.CLOSED : Outcome.NOTHING_OPEN;
    }

    private boolean closeOpen(com.airlinemanager.operations.domain.model.AircraftId aircraftId, Instant gameAt) {
        Optional<FlownSegment> open = replica.findOpenForUpdate(aircraftId);
        if (open.isEmpty()) {
            return false;
        }
        replica.save(open.get().closedAt(gameAt));
        return true;
    }
}
