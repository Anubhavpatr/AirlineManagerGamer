package com.airlinemanager.outbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * The consumer inbox ({@code processed_event}). Every Kafka listener calls
 * {@link #markProcessed(String, UUID)} first, in the same transaction as its state change, and
 * skips the event when it returns {@code false} (a duplicate). Delivery is at-least-once, so
 * duplicates are normal.
 */
public class ProcessedEventStore {

    private static final String INSERT = """
            INSERT INTO processed_event (consumer, event_id, processed_at)
            VALUES (?, ?, now())
            ON CONFLICT (consumer, event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    public ProcessedEventStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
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
        return jdbcTemplate.update(INSERT, consumer, eventId) == 1;
    }
}
