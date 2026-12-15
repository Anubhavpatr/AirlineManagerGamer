package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;

import java.util.Set;

/**
 * Reference data of the catalogue (seeded by migration, read-only, no events): an entity, not an
 * aggregate root, like World's {@code Airport}. Fictional models with our own names and numbers
 * (ADR 0011).
 *
 * @param category   lowest runway category the model can use
 * @param cabinUnits cabin space in Economy-seat units
 * @param price      purchase price
 * @param unlockResearchId the research that unlocks the model for a player ({@code AIR-<modelId>}), or
 *                         {@code null} for a model open from the start (round 8, ADR 0028); a freighter's is
 *                         {@code CRG-<modelId>} (round 13)
 * @param cargoTonnes      a freighter's capacity, 0 for a passenger model (round 13, ADR 0045)
 */
public record AircraftModel(AircraftModelId id, String name, String maker, int rangeKm, int cruiseKmh,
                            RunwayCategory category, int cabinUnits, int maxBusiness, int maxFirst, Money price,
                            Money checkACost, Money checkDCost, String unlockResearchId, int cargoTonnes) {

    public static final String INVALID = ModelSnapshot.INVALID;

    public AircraftModel {
        Preconditions.requireNonBlank(maker, INVALID, "maker is required");
        Preconditions.requireNonNull(price, INVALID, "price is required");
        Preconditions.requireNonNull(checkACost, INVALID, "checkACost is required");
        Preconditions.requireNonNull(checkDCost, INVALID, "checkDCost is required");
        Preconditions.require(price.amount() > 0 && checkACost.amount() > 0 && checkDCost.amount() > 0, INVALID,
                "price and check costs must be positive");
        Preconditions.require(unlockResearchId == null || !unlockResearchId.isBlank(), INVALID,
                "unlockResearchId is null or not blank");
        // Validates the rest.
        new ModelSnapshot(id, name, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst, cargoTonnes);
    }

    /** A passenger model. */
    public AircraftModel(AircraftModelId id, String name, String maker, int rangeKm, int cruiseKmh,
                         RunwayCategory category, int cabinUnits, int maxBusiness, int maxFirst, Money price,
                         Money checkACost, Money checkDCost, String unlockResearchId) {
        this(id, name, maker, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst, price, checkACost,
                checkDCost, unlockResearchId, 0);
    }

    /** A passenger model open from the start (no research gate). */
    public AircraftModel(AircraftModelId id, String name, String maker, int rangeKm, int cruiseKmh,
                         RunwayCategory category, int cabinUnits, int maxBusiness, int maxFirst, Money price,
                         Money checkACost, Money checkDCost) {
        this(id, name, maker, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst, price, checkACost,
                checkDCost, null);
    }

    /** Whether a research must be done before a player can order this model. */
    public boolean isGated() {
        return unlockResearchId != null;
    }

    /** Gated and not among the models the player has unlocked. */
    public boolean isLockedFor(Set<AircraftModelId> unlockedModels) {
        return isGated() && !unlockedModels.contains(id);
    }

    /** @throws ModelLockedException the model is gated and the player has not unlocked it */
    public void requireUnlockedFor(Set<AircraftModelId> unlockedModels) {
        if (isLockedFor(unlockedModels)) {
            throw new ModelLockedException(id.code(), unlockResearchId);
        }
    }

    public ModelSnapshot snapshot() {
        return new ModelSnapshot(id, name, rangeKm, cruiseKmh, category, cabinUnits, maxBusiness, maxFirst,
                cargoTonnes);
    }

    public Money checkCost(CheckType check) {
        return switch (check) {
            case A -> checkACost;
            case D -> checkDCost;
        };
    }
}
