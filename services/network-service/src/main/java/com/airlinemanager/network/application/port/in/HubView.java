package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.application.port.out.HubRouteStats;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;

import java.time.Instant;

/**
 * Read view of a hub (ADR 0015).
 *
 * @param price        whole CASH units; 0 for the free first hub
 * @param routeCount   the hub's {@code ACTIVE} routes
 * @param totalRouteKm their total length, whole km
 * @param cancelReason {@code null} unless {@code CANCELLED}
 * @param activeAt     {@code null} until {@code ACTIVE}
 */
public record HubView(HubId hubId, Iata iata, String name, String city, String countryCode, HubStatus status,
                      long price, boolean free, int runwayCategory, long annualPassengers, long taxPerFlight,
                      int routeCount, long totalRouteKm, String cancelReason, Instant requestedAt, Instant activeAt) {

    public static HubView of(Hub hub, HubRouteStats stats) {
        AirportProfile airport = hub.airport();
        return new HubView(hub.id(), hub.iata(), airport.name(), airport.city(), airport.countryCode(), hub.status(),
                hub.price().amount(), hub.free(), airport.market().runwayCategory(),
                airport.market().annualPassengers(), airport.market().taxPerFlight(), stats.routeCount(),
                stats.totalRouteKm(), hub.cancelReason().map(CancelReason::code).orElse(null), hub.requestedAt(),
                hub.activeAt().orElse(null));
    }
}
