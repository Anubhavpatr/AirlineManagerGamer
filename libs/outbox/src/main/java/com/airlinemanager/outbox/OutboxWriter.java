package com.airlinemanager.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Timestamp;
import java.util.List;

/**
 * Inserts outbox rows using the caller's transaction. Refuses to run outside a transaction: an
 * outbox row written in its own transaction would bring back the dual-write problem.
 */
public class OutboxWriter {

    private static final String INSERT = """
            INSERT INTO outbox_event
                (id, aggregate_type, aggregate_id, event_type, event_version, topic, payload, occurred_at)
            VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public OutboxWriter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void write(List<OutboxMessage> messages) {
        if (messages.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "OutboxWriter must be called inside the transaction that changes the aggregate");
        }
        for (OutboxMessage m : messages) {
            jdbcTemplate.update(INSERT,
                    m.id(), m.aggregateType(), m.aggregateId(), m.eventType(), m.eventVersion(),
                    m.topic(), toJson(m.payload()), Timestamp.from(m.occurredAt()));
        }
    }

    private String toJson(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialise outbox payload " + payload.getClass().getName(), e);
        }
    }
}
