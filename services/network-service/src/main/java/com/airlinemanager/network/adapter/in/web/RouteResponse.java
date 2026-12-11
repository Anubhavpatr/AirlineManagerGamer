package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.RouteView;

/**
 * One route. {@code status}: {@code PENDING_PAYMENT | ACTIVE | CANCELLED | CLOSED};
 * {@code cancelReason} and {@code openedAt} are {@code null} when not applicable. Times ISO-8601 UTC.
 */
record RouteResponse(String routeId, String from, String to, String status, long cost, long distanceKm,
                     String cancelReason, String requestedAt, String openedAt) {

    static RouteResponse from(RouteView r) {
        return new RouteResponse(r.routeId().toString(), r.from().code(), r.to().code(), r.status().name(),
                r.cost(), r.distanceKm(), r.cancelReason(), r.requestedAt().toString(),
                r.openedAt() == null ? null : r.openedAt().toString());
    }
}
