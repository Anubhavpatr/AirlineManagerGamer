package com.airlinemanager.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * The one serialization of the wire envelope (ARCHITECTURE.md section 7): the Kafka record value the
 * {@link OutboxRelay} sends, and what the Pact provider tests return (ADR 0033), so a provider test
 * verifies exactly the bytes production writes.
 */
public final class EventEnvelopes {

    private EventEnvelopes() {
    }

    /**
     * The record value of one outbox row.
     *
     * @param payloadJson the row's stored payload JSON (the payload record serialised by {@link OutboxWriter})
     * @param producer    the producing service ({@code outbox.producer} or {@code spring.application.name})
     * @param objectMapper the outbox mapper ({@link OutboxAutoConfiguration#outboxObjectMapper()})
     */
    public static String toJson(UUID id, String eventType, int eventVersion, String aggregateType,
                                String aggregateId, Instant occurredAt, String payloadJson, String producer,
                                ObjectMapper objectMapper) throws JsonProcessingException {
        EventEnvelope envelope = new EventEnvelope(id, eventType, eventVersion, aggregateType, aggregateId,
                occurredAt, producer, objectMapper.readTree(payloadJson));
        return objectMapper.writeValueAsString(envelope);
    }

    /**
     * The record value an {@link OutboxMessage} becomes once written by {@link OutboxWriter} and sent by
     * the relay: the payload is serialised exactly as the writer stores it, then enveloped as the relay does.
     */
    public static String toJson(OutboxMessage message, String producer, ObjectMapper objectMapper)
            throws JsonProcessingException {
        return toJson(message.id(), message.eventType(), message.eventVersion(), message.aggregateType(),
                message.aggregateId(), message.occurredAt(), objectMapper.writeValueAsString(message.payload()),
                producer, objectMapper);
    }
}
