package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.application.port.in.CargoView;

import java.time.LocalDate;
import java.util.List;

/** Body of {@code GET /api/cargo}. */
record CargoResponse(boolean unlocked, LocalDate gameDay, CharacteristicsResponse characteristics,
                     int passengerDemandPenaltyBp, List<CargoRouteResponse> routes) {

    static CargoResponse from(CargoView v) {
        return new CargoResponse(v.unlocked(), v.gameDay(), new CharacteristicsResponse(v.transit(), v.coverage()),
                v.passengerDemandPenaltyBp(), v.routes().stream().map(CargoRouteResponse::from).toList());
    }
}
