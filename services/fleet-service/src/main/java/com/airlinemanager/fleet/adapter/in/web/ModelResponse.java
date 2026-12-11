package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.domain.model.AircraftModel;

/** A catalogue entry. {@code fits} and {@code maxWeeklyRotations} are {@code null} without {@code routeId}. */
record ModelResponse(String modelId, String name, String maker, int rangeKm, int cruiseKmh, int category,
                     int cabinUnits, int maxBusiness, int maxFirst, long price, long checkACost, long checkDCost,
                     Boolean fits, Integer maxWeeklyRotations) {

    static ModelResponse from(ModelView v) {
        AircraftModel m = v.model();
        return new ModelResponse(m.id().code(), m.name(), m.maker(), m.rangeKm(), m.cruiseKmh(),
                m.category().value(), m.cabinUnits(), m.maxBusiness(), m.maxFirst(), m.price().amount(),
                m.checkACost().amount(), m.checkDCost().amount(), v.fits(), v.maxWeeklyRotations());
    }
}
