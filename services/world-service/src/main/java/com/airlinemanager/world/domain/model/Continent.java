package com.airlinemanager.world.domain.model;

import com.airlinemanager.world.domain.exception.ContinentNotFoundException;

import java.util.Locale;

/**
 * The six inhabited continents of the game world, by UN M49 geoscheme (ADR 0014). The code is
 * what the API carries; the order of the constants is the order the airport browser lists them.
 */
public enum Continent {

    AF("Africa"),
    AS("Asia"),
    EU("Europe"),
    NA("North America"),
    SA("South America"),
    OC("Oceania");

    private final String displayName;

    Continent(String displayName) {
        this.displayName = displayName;
    }

    /** The two-letter code, e.g. {@code EU}. */
    public String code() {
        return name();
    }

    /** The English name, e.g. {@code Europe}. */
    public String displayName() {
        return displayName;
    }

    /**
     * Lenient parsing of user input (trims, upper-cases).
     *
     * @throws ContinentNotFoundException if the value is not one of the six codes
     */
    public static Continent parse(String raw) {
        if (raw != null) {
            String code = raw.trim().toUpperCase(Locale.ROOT);
            for (Continent c : values()) {
                if (c.name().equals(code)) {
                    return c;
                }
            }
        }
        throw new ContinentNotFoundException(raw);
    }
}
