package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Replace an aircraft's week on {@code routeId} with {@code departures} (minutes of the week, any
 * order; the domain judges them).
 */
public record ScheduleAircraftCommand(PlayerId playerId, AircraftId aircraftId, RouteId routeId,
                                      List<Integer> departures) {

    public ScheduleAircraftCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(aircraftId, "aircraftId");
        Objects.requireNonNull(routeId, "routeId");
        Objects.requireNonNull(departures, "departures");
        // A null element is the domain's to reject (fleet.invalid_schedule), so no List.copyOf.
        departures = Collections.unmodifiableList(new ArrayList<>(departures));
    }
}
