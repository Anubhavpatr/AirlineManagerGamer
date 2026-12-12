package com.airlinemanager.research.application.port.in;

import java.time.LocalDate;

/** One budget mini transaction: a day credited, days skipped (catch-up limit), nothing due, or busy. */
public record BudgetOutcome(Kind kind, LocalDate from, LocalDate to, long amount) {

    public enum Kind { CREDITED, SKIPPED, NOTHING_DUE, BUSY }

    public static BudgetOutcome of(Kind kind) {
        return new BudgetOutcome(kind, null, null, 0);
    }

    /** The cursor moved, so the player may have more to do. */
    public boolean progressed() {
        return kind == Kind.CREDITED || kind == Kind.SKIPPED;
    }
}
