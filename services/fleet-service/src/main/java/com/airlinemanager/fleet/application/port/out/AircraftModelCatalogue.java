package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;

import java.util.List;
import java.util.Optional;

/** The read-only catalogue of aircraft models (reference data seeded by migration). */
public interface AircraftModelCatalogue {

    /** Every model, cheapest first. */
    List<AircraftModel> findAll();

    Optional<AircraftModel> findById(AircraftModelId id);
}
