package com.airlinemanager.research.domain.model;

/**
 * What a research item is about. Every GENERAL kind but {@link #BONUS}, {@link #FLEET} and {@link #STAFF} counts toward the
 * level rule. The {@link Track#SERVICES} track has only {@link #SERVICE} items (round 11, ADR 0038);
 * {@link #FLEET} items are on the {@link Track#GENERAL} track and are never a prerequisite of a bonus, and so are
 * {@link #STAFF} items (round 13, ADR 0045). The {@link Track#CARGO} track reuses {@link #AIRCRAFT} (freighters) and
 * {@link #SERVICE} (cargo services).
 */
public enum ResearchKind {
    BANK, LAB, TEAM, OFFICE, CARGO, BONUS, AIRCRAFT, SERVICE, FLEET, STAFF;

    public boolean isBonus() {
        return this == BONUS;
    }

    /** Counts toward the "n items of a general level" rule (not bonus, fleet purchasing or staff). */
    public boolean countsForLevel() {
        return this != BONUS && this != FLEET && this != STAFF;
    }
}
