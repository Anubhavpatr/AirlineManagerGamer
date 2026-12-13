package com.airlinemanager.contracttesting;

import au.com.dius.pact.provider.MessageAndMetadata;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.EventEnvelopes;
import com.airlinemanager.outbox.OutboxAutoConfiguration;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Provider side of a message pact (ADR 0033): the exact Kafka record a domain event becomes. The service's
 * real {@code OutboxDomainEventPublisher} maps the event (through a capturing {@link OutboxWriter}), then
 * {@link EventEnvelopes#toJson(OutboxMessage, String, ObjectMapper)} builds the record value exactly as the
 * outbox relay does, with the outbox's own mapper.
 *
 * <pre>{@code
 * static final WireEnvelopes WIRE = WireEnvelopes.of("research-service",
 *         "com.airlinemanager.research.adapter.out.messaging.OutboxDomainEventPublisher");
 *
 * @PactVerifyProvider("research.ResearchCompleted v1: aircraft unlock")
 * MessageAndMetadata aircraftUnlock() {
 *     return WIRE.message(new ResearchCompleted(...));
 * }
 * }</pre>
 */
public final class WireEnvelopes {

    private static final ObjectMapper OUTBOX_MAPPER = OutboxAutoConfiguration.outboxObjectMapper();

    private final String producer;
    private final CapturingOutboxWriter writer;
    private final DomainEventPublisher publisher;

    private WireEnvelopes(String producer, CapturingOutboxWriter writer, DomainEventPublisher publisher) {
        this.producer = producer;
        this.writer = writer;
        this.publisher = publisher;
    }

    /**
     * @param producer           the service name ({@code spring.application.name}), the envelope's {@code producer}
     * @param publisherClassName the service's (package-private) {@code OutboxDomainEventPublisher}, whose only
     *                           constructor takes an {@link OutboxWriter}
     */
    public static WireEnvelopes of(String producer, String publisherClassName) {
        CapturingOutboxWriter writer = new CapturingOutboxWriter();
        return new WireEnvelopes(producer, writer,
                PackagePrivate.construct(DomainEventPublisher.class, publisherClassName, writer));
    }

    /** The outbox rows the real publisher writes for one event. */
    public List<OutboxMessage> outboxMessages(DomainEvent event) {
        writer.captured.clear();
        publisher.publish(List.of(event));
        return List.copyOf(writer.captured);
    }

    /** The one Kafka record (value and metadata topic, key) the event becomes; fails if it is not exactly one. */
    public MessageAndMetadata message(DomainEvent event) {
        List<OutboxMessage> messages = outboxMessages(event);
        if (messages.size() != 1) {
            throw new IllegalStateException(event.getClass().getSimpleName() + " was published as "
                    + messages.size() + " outbox rows, expected 1");
        }
        return message(messages.get(0), producer);
    }

    /** The Kafka record of one outbox row: value as the relay builds it, metadata topic, key, content type. */
    public static MessageAndMetadata message(OutboxMessage message, String producer) {
        try {
            byte[] value = EventEnvelopes.toJson(message, producer, OUTBOX_MAPPER).getBytes(StandardCharsets.UTF_8);
            return new MessageAndMetadata(value, Map.of(
                    KafkaRecords.TOPIC, message.topic(),
                    KafkaRecords.KEY, message.aggregateId(),
                    "contentType", "application/json"));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise " + message.eventType(), e);
        }
    }

    /** Collects rows instead of persisting them (no transaction, no EntityManager). */
    static final class CapturingOutboxWriter extends OutboxWriter {

        final List<OutboxMessage> captured = new ArrayList<>();

        CapturingOutboxWriter() {
            super(null, OUTBOX_MAPPER);
        }

        @Override
        public void write(List<OutboxMessage> messages) {
            captured.addAll(messages);
        }
    }
}
