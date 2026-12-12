package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.Locale;

/** ISO 3166-1 alpha-2 country code, upper case (e.g. {@code AE}). */
public record CountryCode(String code) {

    public static final String INVALID = "world.invalid_country_code";

    public CountryCode {
        Preconditions.require(code != null && code.matches("[A-Z]{2}"), INVALID,
                "Country code must be two letters A-Z");
    }

    /** Lenient parsing of user input: trims and upper-cases before validating. */
    public static CountryCode parse(String raw) {
        if (raw == null) {
            throw new InvariantViolationException(INVALID, "Country code is required");
        }
        return new CountryCode(raw.trim().toUpperCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return code;
    }
}
