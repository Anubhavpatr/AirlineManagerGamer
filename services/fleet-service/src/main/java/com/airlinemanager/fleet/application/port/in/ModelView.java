package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftModel;

/**
 * A catalogue entry. {@code fits} and {@code maxWeeklyRotations} are {@code null} unless a route was given.
 */
public record ModelView(AircraftModel model, Boolean fits, Integer maxWeeklyRotations) {
}
