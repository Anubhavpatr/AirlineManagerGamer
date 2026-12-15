package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;

/** A cargo service's setting from game day {@code effectiveFrom}, decided at game instant {@code changedAtGame}. */
public record SettingPeriod(CargoServiceId serviceId, LocalDate effectiveFrom, int setting, Instant changedAtGame) {

    public SettingPeriod {
        Preconditions.requireNonNull(serviceId, CargoServices.INVALID, "serviceId is required");
        Preconditions.requireNonNull(effectiveFrom, CargoServices.INVALID, "effectiveFrom is required");
        Preconditions.require(CargoServiceCatalogue.isValidSetting(setting), CargoServices.INVALID,
                "setting must be -2..2");
        Preconditions.requireNonNull(changedAtGame, CargoServices.INVALID, "changedAtGame is required");
    }
}
