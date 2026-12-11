package com.airlinemanager.outbox;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One row of {@code outbox_event}, built by a service's {@code OutboxDomainEventPublisher} from a
 * domain event. {@code payload} is the versioned integration payload record, serialised to JSON.
 *
 * @param id            the domain event's id; becomes {@code eventId}, used by consumers to de-duplicate
 * @param aggregateId   Kafka message key, which gives per-aggregate ordering
 * @param eventType     {@code <context>.<EventName>}, e.g. {@code identity.UserRegistered}
 */
public record OutboxMessage(
        UUID id,
        String aggregateType,
        String aggregateId,
        String eventType,
        int eventVersion,
        String topic,
        Object payload,
        Instant occurredAt
) {
    public OutboxMessage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(aggregateType, "aggregateType");
        Objects.requireNonNull(aggregateId, "aggregateId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (eventVersion < 1) {
            throw new IllegalArgumentException("eventVersion must be >= 1");
        }
    }
}
