package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

/**
 * Takes the player's aircraft off its route (reason {@code player}). Nothing happens if it is not assigned.
 *
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException {@code fleet.aircraft_not_found}
 */
public interface UnassignAircraftUseCase {

    void unassign(PlayerId playerId, AircraftId aircraftId);
}
