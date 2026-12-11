package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;

/**
 * Reconfigures the cabin of an unassigned aircraft in service.
 *
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException     {@code fleet.aircraft_not_found}
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException {@code fleet.aircraft_not_in_service}
 * @throws com.airlinemanager.fleet.domain.exception.AircraftAssignedException     {@code fleet.aircraft_assigned}
 * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException         {@code fleet.invalid_cabin}
 */
public interface ConfigureCabinUseCase {

    AircraftView configureCabin(PlayerId playerId, AircraftId aircraftId, CabinLayout cabin);
}
