package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.util.List;

/** A player's own aircraft. Another player's aircraft is "not found". */
public interface GetFleetQuery {

    /** Every aircraft of the player, every status, newest first. */
    List<AircraftView> listAircraft(PlayerId playerId);

    /** @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException unknown, or not the player's */
    AircraftView getAircraft(PlayerId playerId, AircraftId aircraftId);
}
