package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.Locale;

/** IATA airport code: exactly three letters A–Z, upper case (e.g. {@code DXB}). */
public record Iata(String code) {

    public static final String INVALID = "world.invalid_iata";

    public Iata {
        Preconditions.require(code != null && code.matches("[A-Z]{3}"), INVALID,
                "IATA code must be three letters A-Z");
    }

    /** Lenient parsing of user input: trims and upper-cases before validating. */
    public static Iata parse(String raw) {
        if (raw == null) {
            throw new InvariantViolationException(INVALID, "IATA code is required");
        }
        return new Iata(raw.trim().toUpperCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return code;
    }
}
