package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CheckType;

/** Answer to a check request: it waits for payment of {@code cost} (whole CASH units). */
public record CheckRequestedView(AircraftId aircraftId, CheckType check, long cost) {
}
