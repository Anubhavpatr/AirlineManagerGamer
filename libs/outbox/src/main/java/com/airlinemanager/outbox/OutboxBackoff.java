package com.airlinemanager.outbox;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * Retry delay after a failed send (ADR 0018, rule R3): exponential, capped, with equal jitter.
 * After failed attempt {@code n} (1-based):
 * {@code d = min(max, initial × multiplier^(n-1))}, wait = {@code d/2 + random(0 … d/2)}.
 * Equal jitter keeps at least half of the delay (no hammering) and spreads replicas apart.
 */
public final class OutboxBackoff {

    private final long initialMillis;
    private final double multiplier;
    private final long maxMillis;

    public OutboxBackoff(Duration initial, double multiplier, Duration max) {
        if (initial.isNegative() || initial.isZero()) {
            throw new IllegalArgumentException("backoff initial must be positive");
        }
        if (multiplier < 1.0) {
            throw new IllegalArgumentException("backoff multiplier must be at least 1.0");
        }
        if (max.compareTo(initial) < 0) {
            throw new IllegalArgumentException("backoff max must not be smaller than backoff initial");
        }
        this.initialMillis = initial.toMillis();
        this.multiplier = multiplier;
        this.maxMillis = max.toMillis();
    }

    static OutboxBackoff of(OutboxProperties.Relay relay) {
        return new OutboxBackoff(relay.getBackoffInitial(), relay.getBackoffMultiplier(), relay.getBackoffMax());
    }

    /** The capped delay {@code d} before jitter, for failed attempt {@code attempt} (1-based). */
    public Duration cap(int attempt) {
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt is 1-based: " + attempt);
        }
        double raw = initialMillis * Math.pow(multiplier, attempt - 1); // may be +Infinity: min() handles it
        return Duration.ofMillis((long) Math.min(maxMillis, raw));
    }

    /** The wait before the next attempt: uniformly in {@code [d/2, d]}. */
    public Duration delay(int attempt, RandomGenerator random) {
        long d = cap(attempt).toMillis();
        long half = d / 2;
        long rest = d - half; // so that the upper bound is exactly d for odd d
        return Duration.ofMillis(half + random.nextLong(rest + 1));
    }
}
