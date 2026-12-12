package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;

import java.util.Locale;

/** A three-letter IATA airport code, upper case. */
public record Iata(String code) {

    public static final String INVALID = "operations.invalid_iata";

    public Iata {
        if (code == null || !code.matches("[A-Z]{3}")) {
            throw new InvariantViolationException(INVALID, "An IATA code is three letters, got " + code);
        }
    }

    /** Accepts any case and surrounding blanks. */
    public static Iata parse(String raw) {
        if (raw == null) {
            throw new InvariantViolationException(INVALID, "An IATA code is required");
        }
        return new Iata(raw.strip().toUpperCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return code;
    }
}
