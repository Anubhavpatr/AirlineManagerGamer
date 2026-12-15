package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What an aircraft keeps of its model, copied at purchase: performance and cabin size. Models can be
 * re-seeded later; an aircraft already bought keeps flying as it was sold. Round 13 (ADR 0045): a model has a cabin
 * ({@code cabinUnits > 0}) or is a freighter ({@code cargoTonnes > 0}), never both.
 */
public record ModelSnapshot(AircraftModelId modelId, String name, int rangeKm, int cruiseKmh,
                            RunwayCategory category, int cabinUnits, int maxBusiness, int maxFirst,
                            int cargoTonnes) {

    public static final String INVALID = "fleet.invalid_model";

    public ModelSnapshot {
        Preconditions.requireNonNull(modelId, INVALID, "modelId is required");
        Preconditions.requireNonBlank(name, INVALID, "name is required");
        Preconditions.require(rangeKm > 0, INVALID, "rangeKm must be positive");
        Preconditions.require(cruiseKmh > 0, INVALID, "cruiseKmh must be positive");
        Preconditions.requireNonNull(category, INVALID, "category is required");
        Preconditions.require(cabinUnits >= 0 && cargoTonnes >= 0, INVALID,
                "cabinUnits and cargoTonnes must not be negative");
        Preconditions.require((cabinUnits > 0) != (cargoTonnes > 0), INVALID,
                "a model has a cabin or carries cargo, not both and not neither");
        Preconditions.require(maxBusiness >= 0 && maxFirst >= 0, INVALID, "seat caps must not be negative");
    }

    /** A passenger model. */
    public ModelSnapshot(AircraftModelId modelId, String name, int rangeKm, int cruiseKmh, RunwayCategory category,
                         int cabinUnits, int maxBusiness, int maxFirst) {
        this(modelId, name, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst, 0);
    }

    public boolean isFreighter() {
        return cargoTonnes > 0;
    }
}
