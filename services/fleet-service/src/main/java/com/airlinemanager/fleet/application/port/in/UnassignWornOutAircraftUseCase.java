package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;

/** Unassigns the aircraft (reason {@code worn_out}) if its wear reached the take-off limit. Under the row lock. */
public interface UnassignWornOutAircraftUseCase {

    /** @return {@code true} if it was unassigned */
    boolean unassignIfWornOut(AircraftId aircraftId);
}
