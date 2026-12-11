package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.random.RandomGenerator;

/** An aircraft's registration mark, {@code AM-} plus four characters A–Z or 0–9 (e.g. {@code AM-7Q3K}). Unique per player. */
public record Registration(String value) {

    public static final String INVALID = "fleet.invalid_registration";
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    public Registration {
        Preconditions.require(value != null && value.matches("AM-[A-Z0-9]{4}"), INVALID,
                "Registration must look like AM-7Q3K");
    }

    public static Registration random(RandomGenerator random) {
        StringBuilder mark = new StringBuilder("AM-");
        for (int i = 0; i < 4; i++) {
            mark.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return new Registration(mark.toString());
    }

    @Override
    public String toString() {
        return value;
    }
}
