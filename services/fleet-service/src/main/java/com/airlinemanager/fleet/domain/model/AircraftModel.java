package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Reference data of the catalogue (seeded by migration, read-only, no events): an entity, not an
 * aggregate root, like World's {@code Airport}. Fictional models with our own names and numbers
 * (ADR 0011).
 *
 * @param category   lowest runway category the model can use
 * @param cabinUnits cabin space in Economy-seat units
 * @param price      purchase price
 */
public record AircraftModel(AircraftModelId id, String name, String maker, int rangeKm, int cruiseKmh,
                            RunwayCategory category, int cabinUnits, int maxBusiness, int maxFirst, Money price,
                            Money checkACost, Money checkDCost) {

    public static final String INVALID = ModelSnapshot.INVALID;

    public AircraftModel {
        Preconditions.requireNonBlank(maker, INVALID, "maker is required");
        Preconditions.requireNonNull(price, INVALID, "price is required");
        Preconditions.requireNonNull(checkACost, INVALID, "checkACost is required");
        Preconditions.requireNonNull(checkDCost, INVALID, "checkDCost is required");
        Preconditions.require(price.amount() > 0 && checkACost.amount() > 0 && checkDCost.amount() > 0, INVALID,
                "price and check costs must be positive");
        // Validates the rest.
        new ModelSnapshot(id, name, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst);
    }

    public ModelSnapshot snapshot() {
        return new ModelSnapshot(id, name, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst);
    }

    public Money checkCost(CheckType check) {
        return switch (check) {
            case A -> checkACost;
            case D -> checkDCost;
        };
    }
}
