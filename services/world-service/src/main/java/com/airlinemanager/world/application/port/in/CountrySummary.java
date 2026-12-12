package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Country;

import java.util.Objects;

/** A country with how many airports it has. */
public record CountrySummary(Country country, int airports) {

    public CountrySummary {
        Objects.requireNonNull(country, "country");
    }
}
