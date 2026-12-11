package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Objects;

/**
 * An airport of the game world: reference data, identified by its IATA code. Read-only (seeded by
 * migration). {@code runwayMeters} is the longest runway, which decides which aircraft can use the
 * airport; {@code annualPassengers} sizes it as a market (traffic stars and tax per flight are derived
 * from it by {@link AirportMarketRules}, ADR 0014).
 */
public final class Airport {

    public static final String INVALID = "world.invalid_airport";
    public static final int MAX_TEXT = 100;
    public static final int MAX_RUNWAY_METERS = 10_000;

    private final Iata iata;
    private final String name;
    private final String city;
    private final Country country;
    private final Coordinates location;
    private final int runwayMeters;
    private final AnnualPassengers annualPassengers;

    private Airport(Iata iata, String name, String city, Country country, Coordinates location,
                    int runwayMeters, AnnualPassengers annualPassengers) {
        this.iata = Preconditions.requireNonNull(iata, INVALID, "IATA code is required");
        this.name = text(name, "name");
        this.city = text(city, "city");
        this.country = Preconditions.requireNonNull(country, INVALID, "country is required");
        this.location = Preconditions.requireNonNull(location, INVALID, "location is required");
        Preconditions.require(runwayMeters > 0 && runwayMeters <= MAX_RUNWAY_METERS, INVALID,
                "runwayMeters must be between 1 and " + MAX_RUNWAY_METERS);
        this.runwayMeters = runwayMeters;
        this.annualPassengers = Preconditions.requireNonNull(annualPassengers, INVALID,
                "annual passengers are required");
    }

    public static Airport of(Iata iata, String name, String city, Country country, Coordinates location,
                             int runwayMeters, AnnualPassengers annualPassengers) {
        return new Airport(iata, name, city, country, location, runwayMeters, annualPassengers);
    }

    private static String text(String value, String field) {
        Preconditions.requireNonBlank(value, INVALID, field + " is required");
        Preconditions.require(value.length() <= MAX_TEXT, INVALID, field + " is longer than " + MAX_TEXT);
        return value;
    }

    public Iata iata() { return iata; }
    public String name() { return name; }
    public String city() { return city; }
    public Country country() { return country; }
    public CountryCode countryCode() { return country.code(); }
    public Coordinates location() { return location; }
    public int runwayMeters() { return runwayMeters; }
    public AnnualPassengers annualPassengers() { return annualPassengers; }

    /** Derived from {@link #runwayMeters()}; see {@link RunwayCategory}. */
    public RunwayCategory runwayCategory() { return RunwayCategory.forRunwayMeters(runwayMeters); }

    @Override
    public boolean equals(Object o) {
        return o instanceof Airport other && iata.equals(other.iata);
    }

    @Override
    public int hashCode() {
        return Objects.hash(iata);
    }

    @Override
    public String toString() {
        return "Airport[" + iata + "]";
    }
}
