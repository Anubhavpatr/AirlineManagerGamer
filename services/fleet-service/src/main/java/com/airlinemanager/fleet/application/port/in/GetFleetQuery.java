package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.util.List;

/** A player's own aircraft. Another player's aircraft is "not found". */
public interface GetFleetQuery {

    /** The player's aircraft, newest first: every status except {@code SOLD} (ADR 0020). */
    List<AircraftView> listAircraft(PlayerId playerId);

    /** @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException unknown, or not the player's */
    AircraftView getAircraft(PlayerId playerId, AircraftId aircraftId);
}
