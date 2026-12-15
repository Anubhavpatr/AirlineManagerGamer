package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.domain.model.AircraftModel;

/**
 * A catalogue entry. {@code fits} and {@code maxWeeklyRotations} are {@code null} without {@code routeId}.
 * Round 8 (additive, ADR 0028): {@code locked} (the player has not done the research that unlocks the model)
 * and {@code unlockResearchId} ({@code AIR-<modelId>}, or {@code null} for a model open from the start).
 * Round 13 (additive, ADR 0045): {@code cargoTonnes}, above 0 for a freighter ({@code cabinUnits} 0), else 0.
 */
record ModelResponse(String modelId, String name, String maker, int rangeKm, int cruiseKmh, int category,
                     int cabinUnits, int maxBusiness, int maxFirst, long price, long checkACost, long checkDCost,
                     Boolean fits, Integer maxWeeklyRotations, boolean locked, String unlockResearchId,
                     int cargoTonnes) {

    static ModelResponse from(ModelView v) {
        AircraftModel m = v.model();
        return new ModelResponse(m.id().code(), m.name(), m.maker(), m.rangeKm(), m.cruiseKmh(),
                m.category().value(), m.cabinUnits(), m.maxBusiness(), m.maxFirst(), m.price().amount(),
                m.checkACost().amount(), m.checkDCost().amount(), v.fits(), v.maxWeeklyRotations(), v.locked(),
                m.unlockResearchId(), m.cargoTonnes());
    }
}
