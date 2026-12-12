package com.airlinemanager.operations.domain.model;

import java.time.LocalDate;

/** The settlement job's next step for one player ({@link SettlementCursor#nextStep}). */
public sealed interface SettlementStep {

    /** Every complete game day is settled. */
    record NothingDue() implements SettlementStep {
    }

    /** More than the catch-up limit is due: days {@code from..to} are skipped and logged. */
    record Skip(LocalDate from, LocalDate to) implements SettlementStep {
    }

    /** Settle {@code day}. */
    record Settle(LocalDate day) implements SettlementStep {
    }
}
