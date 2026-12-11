package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.RouteView;

/**
 * One route. {@code status}: {@code PENDING_PAYMENT | ACTIVE | CANCELLED | CLOSED};
 * {@code cancelReason} and {@code openedAt} are {@code null} when not applicable; {@code hubId} is
 * {@code null} for routes requested before routes started at hubs. Times ISO-8601 UTC.
 */
record RouteResponse(String routeId, String hubId, String from, String to, String status, long cost, long grossCost,
                     int discountPercent, long distanceKm, String cancelReason, String requestedAt, String openedAt) {

    static RouteResponse from(RouteView r) {
        return new RouteResponse(r.routeId().toString(), r.hubId() == null ? null : r.hubId().toString(),
                r.from().code(), r.to().code(), r.status().name(), r.cost(), r.grossCost(), r.discountPercent(),
                r.distanceKm(), r.cancelReason(), r.requestedAt().toString(),
                r.openedAt() == null ? null : r.openedAt().toString());
    }
}
