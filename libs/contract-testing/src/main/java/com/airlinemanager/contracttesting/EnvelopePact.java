package com.airlinemanager.contracttesting;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.DslPart;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.core.model.V4Pact;

import java.time.Instant;
import java.util.UUID;

/**
 * Consumer side of a message pact (ADR 0033): our wire envelope (ARCHITECTURE.md section 7) around the
 * payload fields the consumer reads, plus the Kafka topic (exact) and key (any string) as message metadata.
 *
 * <pre>{@code
 * @Pact(consumer = "fleet-service")
 * V4Pact aircraftUnlock(MessagePactBuilder builder) {
 *     return EnvelopePact.event("research.ResearchCompleted", 1)
 *             .aggregate("PlayerResearch", PLAYER)
 *             .topic("research.research.events.v1")
 *             .payload(new PactDslJsonBody().stringType("playerId", PLAYER) ...)
 *             .toPact(builder, "research.ResearchCompleted v1: aircraft unlock");
 * }
 * }</pre>
 *
 * Every matcher has a fixed example (no generator, no current time), so a regeneration is byte-identical.
 * {@code eventType} and {@code eventVersion} are exact (the consumer's routing depends on them); the other
 * envelope fields match by type, {@code eventId} as a uuid, {@code occurredAt} as an ISO-8601 instant as
 * Jackson writes {@link Instant} (fractional seconds optional).
 */
public final class EnvelopePact {

    /** Fixed examples, so pact files do not change between runs. */
    public static final UUID EXAMPLE_EVENT_ID = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
    public static final String EXAMPLE_OCCURRED_AT = "2026-12-14T10:00:00Z";
    /** {@code Instant#toString} / Jackson ISO-8601 in UTC: seconds, optional fraction, {@code Z}. */
    public static final String ISO_INSTANT_REGEX = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z";

    private final String eventType;
    private final int eventVersion;
    private String aggregateType;
    private String aggregateId;
    private String topic;
    private DslPart payload;

    private EnvelopePact(String eventType, int eventVersion) {
        this.eventType = eventType;
        this.eventVersion = eventVersion;
    }

    public static EnvelopePact event(String eventType, int eventVersion) {
        return new EnvelopePact(eventType, eventVersion);
    }

    /** The aggregate type (matched by type) and id, which is also the Kafka key (matched by type). */
    public EnvelopePact aggregate(String aggregateType, String aggregateIdExample) {
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateIdExample;
        return this;
    }

    /** The Kafka topic: exact. */
    public EnvelopePact topic(String topic) {
        this.topic = topic;
        return this;
    }

    /** Only the payload fields this consumer reads (a provider may always send more). */
    public EnvelopePact payload(DslPart payload) {
        this.payload = payload;
        return this;
    }

    /** The whole envelope body. */
    public PactDslJsonBody body() {
        require();
        PactDslJsonBody body = new PactDslJsonBody()
                .uuid("eventId", EXAMPLE_EVENT_ID)
                .stringValue("eventType", eventType)
                .numberValue("eventVersion", eventVersion)
                .stringType("aggregateType", aggregateType)
                .stringType("aggregateId", aggregateId)
                .stringMatcher("occurredAt", ISO_INSTANT_REGEX, EXAMPLE_OCCURRED_AT)
                .stringType("producer", "producer-service");
        return body.object("payload", payload);
    }

    /** Adds this message as one interaction ({@code description} = {@code "<eventType> v<n>[: variant]"}). */
    public MessagePactBuilder addTo(MessagePactBuilder builder, String description) {
        String expectedPrefix = eventType + " v" + eventVersion;
        if (!description.equals(expectedPrefix) && !description.startsWith(expectedPrefix + ": ")) {
            throw new IllegalArgumentException("Description must be \"" + expectedPrefix + "[: variant]\": "
                    + description);
        }
        return builder.expectsToReceive(description)
                .withMetadata(metadata -> metadata
                        .add(KafkaRecords.TOPIC, topic)
                        .like(KafkaRecords.KEY, aggregateId))
                .withContent(body());
    }

    /** One interaction, as a V4 pact. */
    public V4Pact toPact(MessagePactBuilder builder, String description) {
        return addTo(builder, description).toPact(V4Pact.class);
    }

    private void require() {
        if (aggregateType == null || aggregateId == null || topic == null || payload == null) {
            throw new IllegalStateException("EnvelopePact needs aggregate(..), topic(..) and payload(..) for "
                    + eventType);
        }
    }
}
