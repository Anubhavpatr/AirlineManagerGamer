package com.airlinemanager.contracttesting;

import au.com.dius.pact.core.model.V4Interaction;
import org.apache.kafka.clients.consumer.ConsumerRecord;

import java.util.Map;
import java.util.Objects;

/**
 * Builds the {@link ConsumerRecord} a {@code @KafkaListener} method takes, from a pact message: the value is
 * the example's exact bytes, topic and key come from the message metadata written by {@link EnvelopePact}.
 */
public final class KafkaRecords {

    /** Message metadata key of the Kafka topic. */
    public static final String TOPIC = "topic";
    /** Message metadata key of the Kafka record key. */
    public static final String KEY = "key";

    private KafkaRecords() {
    }

    public static ConsumerRecord<String, String> of(String topic, String key, String value) {
        return new ConsumerRecord<>(topic, 0, 0L, key, value);
    }

    /** The record of one pact message (topic and key from its metadata, value = the example body). */
    public static ConsumerRecord<String, String> of(V4Interaction.AsynchronousMessage message) {
        Map<String, Object> metadata = message.getContents().getMetadata();
        String topic = Objects.toString(metadata.get(TOPIC), null);
        String key = Objects.toString(metadata.get(KEY), null);
        if (topic == null) {
            throw new IllegalArgumentException("Pact message \"" + message.getDescription() + "\" has no topic");
        }
        return of(topic, key, body(message));
    }

    /** The example body of a pact message as a string. */
    public static String body(V4Interaction.AsynchronousMessage message) {
        return message.getContents().getContents().valueAsString();
    }
}
