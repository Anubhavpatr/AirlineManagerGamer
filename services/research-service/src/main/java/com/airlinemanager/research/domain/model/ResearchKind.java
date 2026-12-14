package com.airlinemanager.research.domain.model;

/**
 * What a research item is about. Every GENERAL kind but {@link #BONUS} and {@link #FLEET} counts toward the
 * level rule. {@link #SERVICE} items are exactly the {@link Track#SERVICES} track (round 11, ADR 0038);
 * {@link #FLEET} items are on the {@link Track#GENERAL} track and are never a prerequisite of a bonus.
 */
public enum ResearchKind {
    BANK, LAB, TEAM, OFFICE, CARGO, BONUS, AIRCRAFT, SERVICE, FLEET;

    public boolean isBonus() {
        return this == BONUS;
    }

    /** Counts toward the "n items of a general level" rule (not bonus, not fleet purchasing). */
    public boolean countsForLevel() {
        return this != BONUS && this != FLEET;
    }
}
