package com.airlinemanager.joblease;

import java.time.Duration;
import java.util.random.RandomGenerator;

/** Timing rules for scheduled jobs (ADR 0019). */
public final class JobSchedules {

    /** Upper bound of a lease: a crashed holder blocks the job for at most this long. */
    public static final Duration MAX_LEASE = Duration.ofMinutes(5);

    private JobSchedules() {
    }

    /** Lease duration for a job that runs every {@code interval}: 2 × interval, at most 5 minutes. */
    public static Duration leaseDuration(Duration interval) {
        requirePositive(interval);
        Duration twice = interval.multipliedBy(2);
        return twice.compareTo(MAX_LEASE) > 0 ? MAX_LEASE : twice;
    }

    /**
     * Initial delay with jitter: {@code interval + random(0 … interval)}, so replicas started together
     * drift apart instead of all asking for the lease at the same moment.
     */
    public static Duration jitteredInitialDelay(Duration interval, RandomGenerator random) {
        requirePositive(interval);
        long millis = interval.toMillis();
        return Duration.ofMillis(millis + random.nextLong(millis + 1));
    }

    private static void requirePositive(Duration interval) {
        if (interval == null || interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("The job interval must be positive");
        }
    }
}
