package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketEstimate;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.Instant;

/** One open route market as the player sees it: the estimate at the current fares with the current supply. */
public record MarketView(RouteId routeId, Iata from, Iata to, long distanceKm, MarketEstimate estimate,
                         Instant faresChangeableAt) {
}
