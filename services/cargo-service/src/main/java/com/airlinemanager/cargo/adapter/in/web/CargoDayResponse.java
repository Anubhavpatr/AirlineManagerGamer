package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.domain.model.CargoDay;

import java.time.LocalDate;

/** One row of {@code GET /api/cargo/results}. */
record CargoDayResponse(LocalDate gameDay, String status, long tonnes, long revenue, long flightCosts,
                        long serviceCost, long net) {

    static CargoDayResponse from(CargoDay d) {
        return new CargoDayResponse(d.gameDay(), d.status().name(), d.tonnes(), d.revenue(), d.flightCosts(),
                d.serviceCost(), d.net());
    }
}
