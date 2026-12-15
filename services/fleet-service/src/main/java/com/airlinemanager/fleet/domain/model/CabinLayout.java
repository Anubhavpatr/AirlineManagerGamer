package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.fleet.domain.exception.InvalidCabinException;

/**
 * Seats per class. Premium seats take more cabin space: Economy 1 unit, Business {@value #BUSINESS_UNITS},
 * First {@value #FIRST_UNITS} (our weights, ADR 0011). Counts are never negative. Whether the layout fits a
 * given model is {@link #requireFits(ModelSnapshot)}: a passenger aircraft has at least one seat, a freighter none
 * (round 13, ADR 0045).
 */
public record CabinLayout(int economy, int business, int first) {

    public static final int BUSINESS_UNITS = 2;
    public static final int FIRST_UNITS = 3;

    public CabinLayout {
        if (economy < 0 || business < 0 || first < 0) {
            throw new InvalidCabinException("Seat counts must not be negative");
        }
    }

    /** Cabin space used, in Economy-seat units. */
    public long units() {
        return economy + (long) BUSINESS_UNITS * business + (long) FIRST_UNITS * first;
    }

    public long seats() {
        return (long) economy + business + first;
    }

    /** @throws InvalidCabinException if the layout does not fit the model's cabin */
    public void requireFits(ModelSnapshot model) {
        if (model.isFreighter()) {
            if (seats() > 0) {
                throw new InvalidCabinException("A " + model.name() + " is a freighter: it carries no passengers");
            }
            return;
        }
        if (seats() == 0) {
            throw new InvalidCabinException("A cabin needs at least one seat");
        }
        if (business > model.maxBusiness()) {
            throw new InvalidCabinException("At most " + model.maxBusiness() + " Business seats fit a " + model.name());
        }
        if (first > model.maxFirst()) {
            throw new InvalidCabinException("At most " + model.maxFirst() + " First seats fit a " + model.name());
        }
        if (units() > model.cabinUnits()) {
            throw new InvalidCabinException("The layout needs " + units() + " cabin units; a " + model.name()
                    + " has " + model.cabinUnits() + " (Economy 1, Business 2, First 3)");
        }
    }
}
