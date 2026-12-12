package com.airlinemanager.research.domain.model;

/**
 * The effect of a completed research, as published in {@code research.ResearchCompleted}. Consumers
 * must ignore kinds they do not know (new kinds are additive).
 */
public enum EffectKind {
    /** {@code ref} = bankId. */
    BANK_UNLOCK(true, false),
    /** {@code ref} = modelId. */
    AIRCRAFT_UNLOCK(true, false),
    /** {@code value} = the player's new total audit discount, percent. */
    AUDIT_DISCOUNT_PERCENT(false, true),
    /** {@code value} = the player's new total simulation discount, percent. */
    SIMULATION_DISCOUNT_PERCENT(false, true),
    /** {@code value} = the player's new Lab level. */
    LAB_LEVEL(false, true),
    /** No ref, no value. */
    CARGO_UNLOCKED(false, false),
    /** {@code value} = points granted by this research. */
    CHARACTERISTIC_POINTS(false, true);

    private final boolean hasRef;
    private final boolean hasValue;

    EffectKind(boolean hasRef, boolean hasValue) {
        this.hasRef = hasRef;
        this.hasValue = hasValue;
    }

    public boolean hasRef() {
        return hasRef;
    }

    public boolean hasValue() {
        return hasValue;
    }

    /** Effects whose value is the player's running total (the largest value among DONE items). */
    public boolean isTotal() {
        return this == AUDIT_DISCOUNT_PERCENT || this == SIMULATION_DISCOUNT_PERCENT || this == LAB_LEVEL;
    }
}
