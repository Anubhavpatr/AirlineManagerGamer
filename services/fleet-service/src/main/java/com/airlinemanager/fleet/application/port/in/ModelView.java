package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftModel;

/**
 * A catalogue entry. {@code fits} and {@code maxWeeklyRotations} are {@code null} unless a route was given;
 * {@code locked}: the model is gated by a research the player has not done (round 8, ADR 0028).
 */
public record ModelView(AircraftModel model, Boolean fits, Integer maxWeeklyRotations, boolean locked) {

    /** An entry that is not locked. */
    public ModelView(AircraftModel model, Boolean fits, Integer maxWeeklyRotations) {
        this(model, fits, maxWeeklyRotations, false);
    }
}
