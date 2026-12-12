package com.airlinemanager.research.domain.model;

import java.time.LocalDate;

/** What the budget cursor of a player says to do next (one mini transaction each). */
public sealed interface BudgetStep {

    /** Every game day up to today is credited. */
    record NothingDue() implements BudgetStep {
    }

    /** Days {@code from..to} are beyond the catch-up limit: skipped, never credited. */
    record Skip(LocalDate from, LocalDate to) implements BudgetStep {
    }

    /** Credit the budget of {@code day}. */
    record Credit(LocalDate day) implements BudgetStep {
    }
}
