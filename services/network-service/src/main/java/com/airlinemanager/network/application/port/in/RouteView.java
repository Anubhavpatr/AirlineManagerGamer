package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;

import java.time.Instant;

/**
 * Read view of a route.
 *
 * @param hubId           {@code null} for routes requested before routes started at hubs (ADR 0015)
 * @param cost            what the player pays, whole CASH units
 * @param grossCost       the price before the discount, whole CASH units
 * @param discountPercent the hub discount taken off {@code grossCost}
 * @param cancelReason    {@code null} unless {@code CANCELLED}
 * @param openedAt        {@code null} until {@code ACTIVE}
 */
public record RouteView(RouteId routeId, HubId hubId, Iata from, Iata to, RouteStatus status, long cost,
                        long grossCost, int discountPercent, long distanceKm, String cancelReason, Instant requestedAt,
                        Instant openedAt) {

    public static RouteView of(Route route) {
        return new RouteView(route.id(), route.hubId().orElse(null), route.origin().iata(),
                route.destination().iata(), route.status(), route.openingCost().amount(), route.grossCost().amount(),
                route.discountPercent(), route.distanceKm(),
                route.cancelReason().map(CancelReason::code).orElse(null),
                route.requestedAt(), route.openedAt().orElse(null));
    }
}
