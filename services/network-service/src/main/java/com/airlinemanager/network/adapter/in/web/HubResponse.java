package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.HubView;

/**
 * One hub (ADR 0015). {@code status}: {@code PENDING_PAYMENT | ACTIVE | CANCELLED}; {@code price}
 * whole CASH units; accepted aircraft categories are {@code 1..runwayCategory}; {@code routeCount}
 * and {@code totalRouteKm} count the hub's active routes; {@code cancelReason} and {@code activeAt}
 * may be {@code null}. Times ISO-8601 UTC.
 */
record HubResponse(String hubId, String iata, String name, String city, String countryCode, String status,
                   long price, boolean free, int runwayCategory, long annualPassengers, long taxPerFlight,
                   int routeCount, long totalRouteKm, String cancelReason, String requestedAt, String activeAt) {

    static HubResponse from(HubView h) {
        return new HubResponse(h.hubId().toString(), h.iata().code(), h.name(), h.city(), h.countryCode(),
                h.status().name(), h.price(), h.free(), h.runwayCategory(), h.annualPassengers(), h.taxPerFlight(),
                h.routeCount(), h.totalRouteKm(), h.cancelReason(), h.requestedAt().toString(),
                h.activeAt() == null ? null : h.activeAt().toString());
    }
}
