package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** A country (or territory with its own ISO 3166-1 code) of the game world: reference data. */
public record Country(CountryCode code, String name, Continent continent) {

    public static final String INVALID = "world.invalid_country";
    public static final int MAX_NAME = 100;

    public Country {
        Preconditions.requireNonNull(code, INVALID, "Country code is required");
        Preconditions.requireNonBlank(name, INVALID, "Country name is required");
        Preconditions.require(name.length() <= MAX_NAME, INVALID, "Country name is longer than " + MAX_NAME);
        Preconditions.requireNonNull(continent, INVALID, "Continent is required");
    }
}
