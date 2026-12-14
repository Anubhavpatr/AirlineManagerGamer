package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The one envelope serialization shared by the relay and the Pact provider tests (ADR 0033). */
class EventEnvelopesTest {

    static final ObjectMapper MAPPER = OutboxAutoConfiguration.outboxObjectMapper();

    record Payload(String playerId, long amount, Instant at) {
    }

    @Test
    void theRecordValueHasTheEnvelopeFieldsInOrderAndThePayloadAsJson() throws Exception {
        UUID id = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
        String json = EventEnvelopes.toJson(id, "test.Happened", 1, "Thing", "agg-1",
                Instant.parse("2026-12-14T10:00:00.5Z"), "{\"b\":2,\"a\":1}", "test-service", MAPPER);

        assertThat(json).isEqualTo("{\"eventId\":\"0f8fad5b-d9cb-469f-a165-70867728950e\",\"eventType\":\"test.Happened\","
                + "\"eventVersion\":1,\"aggregateType\":\"Thing\",\"aggregateId\":\"agg-1\","
                + "\"occurredAt\":\"2026-12-14T10:00:00.500Z\",\"producer\":\"test-service\",\"payload\":{\"b\":2,\"a\":1}}");
    }

    @Test
    void anOutboxMessageGivesTheSameValueAsItsStoredRow() throws Exception {
        Payload payload = new Payload("p-1", 42, Instant.parse("2026-12-14T10:00:00Z"));
        OutboxMessage message = new OutboxMessage(UUID.randomUUID(), "Thing", "agg-1", "test.Happened", 2,
                "test.topic.v1", payload, Instant.parse("2026-12-14T10:00:00Z"));

        String fromMessage = EventEnvelopes.toJson(message, "test-service", MAPPER);
        String fromRow = EventEnvelopes.toJson(message.id(), message.eventType(), message.eventVersion(),
                message.aggregateType(), message.aggregateId(), message.occurredAt(),
                MAPPER.writeValueAsString(payload), "test-service", MAPPER);

        assertThat(fromMessage).isEqualTo(fromRow)
                .contains("\"payload\":{\"playerId\":\"p-1\",\"amount\":42,\"at\":\"2026-12-14T10:00:00Z\"}");
    }
}
