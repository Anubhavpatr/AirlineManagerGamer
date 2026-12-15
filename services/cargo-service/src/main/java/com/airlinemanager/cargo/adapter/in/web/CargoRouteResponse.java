package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.application.port.in.CargoRouteView;

import java.time.Instant;

/** One route of {@code GET /api/cargo} and the body of {@code PUT /api/cargo/routes/{routeId}/rate}. */
record CargoRouteResponse(String routeId, String from, String to, long distanceKm, long demandPerDay,
                          long referenceRate, long rate, Long nextRate, Instant rateChangeableAt, long capacityPerDay,
                          int freighters) {

    static CargoRouteResponse from(CargoRouteView v) {
        return new CargoRouteResponse(v.routeId().toString(), v.from().toString(), v.to().toString(), v.distanceKm(),
                v.demandPerDay(), v.referenceRate(), v.rate(), v.nextRate(), v.rateChangeableAt(), v.capacityPerDay(),
                v.freighters());
    }
}
