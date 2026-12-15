package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The freighter replica: assignment segments by game time. */
public interface FreighterSegments {

    /** Transaction-scoped advisory lock of one aircraft: its segments change one event at a time. */
    void lockAircraft(AircraftId aircraftId);

    /** Locks the aircraft's open segment ({@code PESSIMISTIC_WRITE}), if it has one. */
    Optional<FreighterSegment> findOpenForUpdate(AircraftId aircraftId);

    void save(FreighterSegment segment);

    /** The player's segments that touch {@code [fromGame, toGame)}. */
    List<FreighterSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame);

    List<FreighterSegment> findOpenByPlayer(PlayerId playerId);

    List<FreighterSegment> findOpenByRoute(RouteId routeId);
}
