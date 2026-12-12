package com.airlinemanager.outbox;

/**
 * Relay state of an {@code outbox_event} row (ADR 0018).
 * <ul>
 *   <li>{@link #PENDING}: waiting for its next attempt, or in flight under a lease;</li>
 *   <li>{@link #PUBLISHED}: acknowledged by Kafka; deleted after {@code outbox.relay.retention};</li>
 *   <li>{@link #DEAD}: given up after {@code outbox.relay.max-attempts}; kept for a human, see
 *       {@code last_error}. Re-queue with the one-line SQL in ADR 0018.</li>
 * </ul>
 */
public enum OutboxStatus {
    PENDING,
    PUBLISHED,
    DEAD
}
