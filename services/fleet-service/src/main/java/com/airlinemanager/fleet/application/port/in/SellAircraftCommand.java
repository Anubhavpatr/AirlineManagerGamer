package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.util.Objects;

/** Sell {@code aircraftId} if it is worth at least {@code minValue} (whole CASH units, the accepted quote). */
public record SellAircraftCommand(PlayerId playerId, AircraftId aircraftId, long minValue) {

    public SellAircraftCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(aircraftId, "aircraftId");
    }
}
