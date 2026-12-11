package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Continent;

import java.util.Objects;

/** A continent with how many countries and airports it has. */
public record ContinentSummary(Continent continent, int countries, int airports) {

    public ContinentSummary {
        Objects.requireNonNull(continent, "continent");
    }
}
