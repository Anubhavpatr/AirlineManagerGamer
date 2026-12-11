package com.airlinemanager.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * Persists outbox rows in the caller's transaction. Refuses to run outside a transaction: an
 * outbox row written in its own transaction would bring back the dual-write problem.
 */
public class OutboxWriter {

    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    public OutboxWriter(EntityManager entityManager, ObjectMapper objectMapper) {
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void write(List<OutboxMessage> messages) {
        if (messages.isEmpty()) {
            return;
        }
        // Also checked explicitly, for callers that construct the writer outside Spring.
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "OutboxWriter must be called inside the transaction that changes the aggregate");
        }
        for (OutboxMessage message : messages) {
            entityManager.persist(new OutboxEventEntity(message, toJson(message.payload())));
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
