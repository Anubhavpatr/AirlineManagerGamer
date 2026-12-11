package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

/** Loading the player's own aircraft: another player's aircraft is "not found". */
final class Lookups {

    private Lookups() {
    }

    static Aircraft ownAircraftForUpdate(AircraftRepository aircraft, PlayerId playerId, AircraftId aircraftId) {
        return aircraft.findByIdForUpdate(aircraftId)
                .filter(a -> a.isOwnedBy(playerId))
                .orElseThrow(() -> new AircraftNotFoundException("No aircraft " + aircraftId));
    }
}
