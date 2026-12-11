package com.airlinemanager.outbox;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

/**
 * The published-language envelope written to Kafka (ARCHITECTURE.md section 7). Consumers parse
 * this, check {@link #eventId()} against their inbox, then map {@link #payload()} to their own
 * payload record. Unknown fields are ignored so additive changes stay compatible.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(
        UUID eventId,
        String eventType,
        int eventVersion,
        String aggregateType,
        String aggregateId,
        Instant occurredAt,
        String producer,
        JsonNode payload
) {
}
