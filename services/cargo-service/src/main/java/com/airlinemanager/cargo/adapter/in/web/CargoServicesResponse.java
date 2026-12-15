package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.application.port.in.CargoServicesView;
import com.airlinemanager.cargo.domain.model.CargoService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Body of {@code GET /api/cargo/services} and {@code PUT /api/cargo/services/{serviceId}}. */
record CargoServicesResponse(List<Line> services, CharacteristicsResponse points, int passengerDemandPenaltyBp) {

    record Line(String serviceId, String group, String characteristic, int pointsPerStep, int setting,
                Integer nextSetting, LocalDate effectiveFrom, Instant changeableAt, boolean budgetUnlocked,
                boolean premiumUnlocked, int passengerDemandPerStepBp) {
    }

    static CargoServicesResponse from(CargoServicesView v) {
        return new CargoServicesResponse(v.services().stream().map(CargoServicesResponse::line).toList(),
                new CharacteristicsResponse(v.transit(), v.coverage()), v.passengerDemandPenaltyBp());
    }

    private static Line line(CargoServicesView.Line l) {
        CargoService s = l.service();
        return new Line(s.serviceId().name(), s.group().name(), s.characteristic().name(), s.pointsPerStep(),
                l.setting(), l.nextSetting(), l.effectiveFrom(), l.changeableAt(), l.budgetUnlocked(),
                l.premiumUnlocked(), s.passengerDemandPerStepBp());
    }
}
