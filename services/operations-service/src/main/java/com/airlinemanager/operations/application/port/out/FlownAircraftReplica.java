package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The flown-aircraft replica: assignment segments ({@code flown_aircraft}). */
public interface FlownAircraftReplica {

    /**
     * Advisory xact lock {@code operations.aircraft:<aircraftId>}: the aircraft's lock, taken before its
     * open segment is read, closed or opened (the row may not exist yet).
     */
    void lockAircraft(AircraftId aircraftId);

    /** The aircraft's open segment, {@code PESSIMISTIC_WRITE}. */
    Optional<FlownSegment> findOpenForUpdate(AircraftId aircraftId);

    /** Inserts a new segment or updates its {@code to_game}. */
    void save(FlownSegment segment);

    /** The player's segments in force at some point of {@code [fromGame, toGame)}. */
    List<FlownSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame);

    /** Open segments of a route (current supply). */
    List<FlownSegment> findOpenByRoute(RouteId routeId);
}
