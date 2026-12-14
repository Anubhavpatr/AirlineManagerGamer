package com.airlinemanager.contracttesting;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.provider.MessageAndMetadata;
import com.airlinemanager.outbox.OutboxMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractTestingTest {

    static EnvelopePact example() {
        return EnvelopePact.event("test.Happened", 1).aggregate("Thing", "agg-1").topic("test.topic.v1")
                .payload(new PactDslJsonBody().stringType("name", "x"));
    }

    @Test
    void anEnvelopeMessageBecomesTheConsumerRecordOfItsTopicAndKey() {
        V4Pact pact = example().toPact(new MessagePactBuilder(PactSpecVersion.V4).consumer("c").hasPactWith("p"),
                "test.Happened v1: variant");
        V4Interaction.AsynchronousMessage message = (V4Interaction.AsynchronousMessage) pact.getInteractions().get(0);

        ConsumerRecord<String, String> record = KafkaRecords.of(message);

        assertThat(record.topic()).isEqualTo("test.topic.v1");
        assertThat(record.key()).isEqualTo("agg-1");
        assertThat(record.value()).contains("\"eventType\":\"test.Happened\"", "\"eventVersion\":1",
                "\"eventId\":\"" + EnvelopePact.EXAMPLE_EVENT_ID + "\"", "\"payload\":{\"name\":\"x\"}");
    }

    @Test
    void descriptionsFollowTheSharedVocabulary() {
        MessagePactBuilder builder = new MessagePactBuilder(PactSpecVersion.V4).consumer("c").hasPactWith("p");
        assertThatThrownBy(() -> example().toPact(builder, "something else"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> example().toPact(builder, "test.Happened v2"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aWireMessageCarriesTheRelayValueAndTopicAndKey() {
        OutboxMessage row = new OutboxMessage(UUID.fromString(EnvelopePact.EXAMPLE_EVENT_ID.toString()), "Thing",
                "agg-1", "test.Happened", 1, "test.topic.v1", new Payload("x"), Instant.parse("2026-12-14T10:00:00Z"));

        MessageAndMetadata message = WireEnvelopes.message(row, "test-service");

        assertThat(new String(message.getMessageData(), StandardCharsets.UTF_8)).isEqualTo(
                "{\"eventId\":\"" + EnvelopePact.EXAMPLE_EVENT_ID + "\",\"eventType\":\"test.Happened\",\"eventVersion\":1,"
                        + "\"aggregateType\":\"Thing\",\"aggregateId\":\"agg-1\",\"occurredAt\":\"2026-12-14T10:00:00Z\","
                        + "\"producer\":\"test-service\",\"payload\":{\"name\":\"x\"}}");
        assertThat(message.getMetadata()).containsEntry("topic", "test.topic.v1").containsEntry("key", "agg-1");
    }

    @Test
    void theInstantRegexAcceptsWhatJacksonWrites() {
        assertThat("2026-12-14T10:00:00Z").matches(EnvelopePact.ISO_INSTANT_REGEX);
        assertThat("2026-12-14T10:00:00.123456Z").matches(EnvelopePact.ISO_INSTANT_REGEX);
        assertThat("2026-12-14T10:00:00+01:00").doesNotMatch(EnvelopePact.ISO_INSTANT_REGEX);
    }

    record Payload(String name) {
    }
}
