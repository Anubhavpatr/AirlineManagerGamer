package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;

/**
 * The half-open time range {@code [from, to)} a cash-flow summary covers (ADR 0025). Ranges laid
 * side by side never count a movement twice.
 */
public record CashFlowPeriod(Instant from, Instant to) {

    public static final String INVALID = "wallet.invalid_range";
    public static final String TOO_LARGE = "wallet.range_too_large";
    public static final Duration MAX_LENGTH = Duration.ofDays(31);
    public static final Duration DEFAULT_LENGTH = Duration.ofDays(7);

    public CashFlowPeriod {
        Preconditions.requireNonNull(from, INVALID, "from is required");
        Preconditions.requireNonNull(to, INVALID, "to is required");
        Preconditions.require(from.isBefore(to), INVALID, "from must be before to");
        Preconditions.require(Duration.between(from, to).compareTo(MAX_LENGTH) <= 0, TOO_LARGE,
                "A summary covers at most " + MAX_LENGTH.toDays() + " days");
    }

    /**
     * Fills in what the client left out: {@code to} defaults to {@code now}, {@code from} to
     * {@link #DEFAULT_LENGTH} before {@code to}.
     */
    public static CashFlowPeriod resolve(Instant from, Instant to, Instant now) {
        Instant end = to != null ? to : now;
        Instant start = from != null ? from : end.minus(DEFAULT_LENGTH);
        return new CashFlowPeriod(start, end);
    }

    public boolean contains(Instant instant) {
        return !instant.isBefore(from) && instant.isBefore(to);
    }
}
