package com.airlinemanager.progression.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.airlinemanager.progression.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.progression.application.port.in.GameWorldStartedFact;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Consumer pact progression-service ← world-service: {@code world.GameWorldStarted} v1 sets the cached game clock. */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "world-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class WorldEventsPactTest {

    final RecordingPort<CacheGameClockUseCase> port = RecordingPort.of(CacheGameClockUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.progression.adapter.in.messaging.WorldEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "progression-service")
    V4Pact gameWorldStarted(MessagePactBuilder builder) {
        return EnvelopePact.event("world.GameWorldStarted", 1)
                .aggregate("GameWorld", "main")
                .topic("world.world.events.v1")
                .payload(new PactDslJsonBody()
                        .stringMatcher("gameEpoch", EnvelopePact.ISO_INSTANT_REGEX, "2026-01-01T00:00:00Z")
                        .stringMatcher("startedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T09:00:00Z")
                        .integerType("speed", 60))
                .toPact(builder, "world.GameWorldStarted v1");
    }

    @Test
    @PactTestFor(pactMethod = "gameWorldStarted")
    void theGameClockIsCached(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        GameWorldStartedFact fact = port.only("gameWorldStarted", GameWorldStartedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.gameEpoch()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(fact.startedAt()).isEqualTo(Instant.parse("2026-12-14T09:00:00Z"));
        assertThat(fact.speed()).isEqualTo(60);
    }
}
