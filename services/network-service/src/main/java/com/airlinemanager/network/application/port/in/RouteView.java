package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;

import java.time.Instant;

/**
 * Read view of a route.
 *
 * @param cost         opening cost in whole CASH units
 * @param cancelReason {@code null} unless {@code CANCELLED}
 * @param openedAt     {@code null} until {@code ACTIVE}
 */
public record RouteView(RouteId routeId, Iata from, Iata to, RouteStatus status, long cost, long distanceKm,
                        String cancelReason, Instant requestedAt, Instant openedAt) {

    public static RouteView of(Route route) {
        return new RouteView(route.id(), route.origin().iata(), route.destination().iata(), route.status(),
                route.openingCost().amount(), route.distanceKm(),
                route.cancelReason().map(CancelReason::code).orElse(null),
                route.requestedAt(), route.openedAt().orElse(null));
    }
}
