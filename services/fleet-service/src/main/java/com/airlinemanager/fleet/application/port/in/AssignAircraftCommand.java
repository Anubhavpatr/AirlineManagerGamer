package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.Objects;

public record AssignAircraftCommand(PlayerId playerId, AircraftId aircraftId, RouteId routeId, int weeklyRotations) {

    public AssignAircraftCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(aircraftId, "aircraftId");
        Objects.requireNonNull(routeId, "routeId");
    }
}
