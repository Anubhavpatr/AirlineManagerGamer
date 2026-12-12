package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.model.Fares;
import jakarta.validation.constraints.NotNull;

/** {@code PUT …/fares} and {@code POST …/simulations}: whole CASH per class. */
record FaresRequest(@NotNull Long economy, @NotNull Long business, @NotNull Long first) {

    /** A fare below 1 is out of range like any other fare outside the bounds. */
    Fares toFares() {
        if (economy < 1 || business < 1 || first < 1) {
            throw new FareOutOfRangeException("Every fare must be at least 1");
        }
        return new Fares(economy, business, first);
    }
}
