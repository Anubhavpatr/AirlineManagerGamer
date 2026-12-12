package com.airlinemanager.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The relay's database side (ADR 0018). Every method is <b>one short mini transaction of its own</b>
 * that commits before it returns; no method makes a network call and no method may be called with
 * a transaction already open around it. The production implementation is {@link JpaOutboxStore};
 * unit tests use a fake.
 */
interface OutboxStore {

    /** A row claimed for one send: what is needed to build the Kafka record. */
    record ClaimedEvent(UUID id, String aggregateType, String aggregateId, String eventType,
                        int eventVersion, String topic, String payload, Instant occurredAt,
                        int attempts) {
    }

    /** A row that just became {@link OutboxStatus#DEAD} through the reaper. */
    record DeadEvent(UUID id, String eventType, int attempts, String lastError) {
    }

    /** Tick step 1: {@code PENDING} rows whose lease expired and that used all attempts become {@code DEAD}. */
    List<DeadEvent> reapExhausted(Instant now, int maxAttempts);

    /**
     * Tick step 2: claims up to {@code limit} due rows (at most one per aggregate, the oldest),
     * leases them until {@code lockedUntil} under {@code token} and counts the attempt.
     * Returned in {@code (occurred_at, id)} order.
     */
    List<ClaimedEvent> claim(Instant now, Instant lockedUntil, UUID token, int maxAttempts, int limit);

    /** Success callback. {@code false}: the lease was lost (fenced by {@code token}); nothing changed. */
    boolean markPublished(UUID id, UUID token, Instant now);

    /** Failure callback, attempts left: retry at {@code nextAttemptAt}. {@code false}: lease lost. */
    boolean reschedule(UUID id, UUID token, Instant nextAttemptAt, String error);

    /** Failure callback, last attempt: {@code DEAD}. {@code false}: lease lost. */
    boolean markDead(UUID id, UUID token, Instant now, String error);

    /** Cleanup: deletes at most {@code limit} {@code PUBLISHED} rows published before {@code cutoff}. */
    int deletePublishedBefore(Instant cutoff, int limit);

    /** {@code occurred_at} of the oldest {@code PENDING} row, for the backlog-age gauge. */
    Optional<Instant> oldestPendingOccurredAt();
}
