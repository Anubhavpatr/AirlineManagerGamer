package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * Operations' replica of a player's daily payroll (round 10 brief, B1; not an aggregate), from
 * {@code staff.WorkforceChanged} v1: the newer {@code changedAt} wins, so redeliveries and reordering never bring an
 * older payroll back. Read at settlement and stored on the daily result.
 */
public record PayrollRate(PlayerId playerId, long dailyPayroll, Instant changedAt) {

    public static final String INVALID = "operations.invalid_payroll_rate";

    public PayrollRate {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(dailyPayroll >= 0, INVALID, "dailyPayroll must not be negative");
        Preconditions.requireNonNull(changedAt, INVALID, "changedAt is required");
    }

    /** This rate after a {@code WorkforceChanged} of {@code at} (itself unless {@code at} is newer). */
    public PayrollRate apply(long newDailyPayroll, Instant at) {
        Preconditions.requireNonNull(at, INVALID, "at is required");
        return at.isAfter(changedAt) ? new PayrollRate(playerId, newDailyPayroll, at) : this;
    }

    /** The payroll a settlement stores: the replicated rate, 0 before staff ever reported one. */
    public static long dailyPayroll(java.util.Optional<PayrollRate> rate) {
        return rate.map(PayrollRate::dailyPayroll).orElse(0L);
    }
}
