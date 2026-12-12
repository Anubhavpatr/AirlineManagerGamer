package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The daily research budget (ours): {@code base + perLabLevel × labLevel} R$ per game day; defaults
 * {@code 200,000 + 100,000 × labLevel}, {@code labLevel} 0..4.
 */
public record DailyBudget(long base, long perLabLevel) {

    public static final String INVALID = "research.invalid_budget";

    public DailyBudget {
        Preconditions.require(base > 0, INVALID, "The base budget is positive");
        Preconditions.require(perLabLevel >= 0, INVALID, "The budget per Lab level is not negative");
    }

    public long amount(int labLevel) {
        Preconditions.require(labLevel >= 0 && labLevel <= ResearchItem.MAX_LEVEL, INVALID,
                "labLevel must be 0 to " + ResearchItem.MAX_LEVEL);
        return Math.addExact(base, Math.multiplyExact(perLabLevel, labLevel));
    }
}
