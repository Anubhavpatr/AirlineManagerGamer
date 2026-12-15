package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.cargo.application.port.in.FreighterAssignedFact;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Freighter segments from {@code fleet.AircraftAssigned} / {@code AircraftUnassigned}, placed in game time at the
 * event's {@code occurredAt} with the cached game clock, as operations' flown aircraft.
 *
 * <p>Lock order: advisory xact lock {@code cargo.aircraft:<aircraftId>}, then the aircraft's open segment
 * ({@code PESSIMISTIC_WRITE}). Backstop: one open segment per aircraft ({@code ux_freighter_segment_open}).
 */
public class ReplicateFreightersService implements ReplicateFreightersUseCase {

    private final FreighterSegments segments;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateFreightersService(FreighterSegments segments, GameClockRepository clocks,
                                      ProcessedEvents processedEvents) {
        this.segments = segments;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome freighterAssigned(FreighterAssignedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        segments.lockAircraft(f.aircraftId());
        boolean closed = closeOpen(f.aircraftId(), gameAt);
        segments.save(FreighterSegment.open(f.aircraftId(), f.routeId(), f.playerId(), f.cargoTonnes(),
                f.departures(), f.roundTripMinutes(), gameAt));
        return closed ? Outcome.REOPENED : Outcome.OPENED;
    }

    @Override
    @Transactional
    public Outcome aircraftUnassigned(AircraftUnassignedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        segments.lockAircraft(f.aircraftId());
        return closeOpen(f.aircraftId(), gameAt) ? Outcome.CLOSED : Outcome.NOTHING_OPEN;
    }

    private boolean closeOpen(AircraftId aircraftId, Instant gameAt) {
        Optional<FreighterSegment> open = segments.findOpenForUpdate(aircraftId);
        open.ifPresent(s -> segments.save(s.closedAt(gameAt)));
        return open.isPresent();
    }
}
