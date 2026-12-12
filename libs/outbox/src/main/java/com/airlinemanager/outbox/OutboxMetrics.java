package com.airlinemanager.outbox;

import java.util.function.DoubleSupplier;

/**
 * Relay metrics (ADR 0018). {@link MicrometerOutboxMetrics} when a {@code MeterRegistry} bean
 * exists, otherwise {@link #NOOP}.
 */
interface OutboxMetrics {

    OutboxMetrics NOOP = new OutboxMetrics() {
    };

    /** Rows claimed by one tick. */
    default void claimed(int count) {
    }

    /** One row acknowledged by Kafka and marked {@code PUBLISHED}. */
    default void published() {
    }

    /** One failed attempt (timeout, broker error, unbuildable record), including the last one. */
    default void failed() {
    }

    /** One row became {@code DEAD} (failure callback on the last attempt, or the reaper). */
    default void dead() {
    }

    /** Registers the backlog-age gauge; {@code ageSeconds} is evaluated when the gauge is read. */
    default void oldestPendingAge(DoubleSupplier ageSeconds) {
    }
}
