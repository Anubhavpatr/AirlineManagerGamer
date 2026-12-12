package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.RequestId;

/** A completed sale: {@code value} (whole CASH units) is credited to the wallet under {@code requestId}. */
public record SaleView(AircraftId aircraftId, long value, RequestId requestId) {
}
