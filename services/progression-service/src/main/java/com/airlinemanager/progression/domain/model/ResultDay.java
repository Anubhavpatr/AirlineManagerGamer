package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The structural profit of one daily result event (round 9 brief, A): Operations' {@code structuralProfit}
 * when the event carries it; else {@code profit} (round 7 and 8 events); else, for a {@code DailyResultUnpaid}
 * without {@code profit}, {@code −amount}.
 */
public record ResultDay(long structuralProfit, boolean structural) {

    public static ResultDay of(Long structuralProfit, Long profit, Long unpaidAmount) {
        if (structuralProfit != null) {
            return new ResultDay(structuralProfit, true);
        }
        if (profit != null) {
            return new ResultDay(profit, false);
        }
        Preconditions.requireNonNull(unpaidAmount, Standing.INVALID,
                "a result needs structuralProfit, profit or (unpaid) amount");
        return new ResultDay(Math.negateExact(unpaidAmount), false);
    }
}
