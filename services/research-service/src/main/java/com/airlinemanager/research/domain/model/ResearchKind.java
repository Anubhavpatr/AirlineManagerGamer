package com.airlinemanager.research.domain.model;

/** What a research item is about. Every GENERAL kind but {@link #BONUS} counts toward the level rule. */
public enum ResearchKind {
    BANK, LAB, TEAM, OFFICE, CARGO, BONUS, AIRCRAFT;

    public boolean isBonus() {
        return this == BONUS;
    }
}
