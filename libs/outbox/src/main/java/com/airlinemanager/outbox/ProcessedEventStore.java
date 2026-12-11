package com.airlinemanager.outbox;

import jakarta.persistence.EntityManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * The consumer inbox ({@code processed_event}). Every Kafka listener calls
 * {@link #markProcessed(String, UUID)} first, in the same transaction as its state change, and
 * skips the event when it returns {@code false} (a duplicate). Delivery is at-least-once, so
 * duplicates are normal.
 *
 * <p>Native query (allowed by ARCHITECTURE.md section 9): {@code INSERT … ON CONFLICT DO NOTHING}
 * has no JPQL equivalent. {@code find} + {@code persist} races when the same event is delivered
 * twice concurrently: both finds miss, and the loser's constraint violation marks its whole
 * transaction rollback-only, undoing the consumer's work and forcing a retry.
 */
public class ProcessedEventStore {

    private static final String INSERT = """
            INSERT INTO processed_event (consumer, event_id, processed_at)
            VALUES (:consumer, :eventId, now())
            ON CONFLICT (consumer, event_id) DO NOTHING
            """;

    private final EntityManager entityManager;

    public ProcessedEventStore(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * @return {@code true} if this is the first time {@code consumer} sees {@code eventId} and the
     *         caller should apply the event; {@code false} if it was already processed.
     */
    public boolean markProcessed(String consumer, UUID eventId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "ProcessedEventStore must be called inside the transaction that applies the event");
        }
        int inserted = entityManager.createNativeQuery(INSERT)
                .setParameter("consumer", consumer)
                .setParameter("eventId", eventId)
                .executeUpdate();
        return inserted == 1;
    }
}
