package com.airlinemanager.cargo.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.cargo.application.port.in.CargoUnlocksFact;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact cargo-service ← research-service (round 13 brief C-f): {@code research.ResearchCompleted} v1 that opens
 * cargo ({@code CARGO_UNLOCKED}) or both ends of a cargo service ({@code CARGO_SERVICE_UNLOCK}).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String CONSUMER = "cargo-service";
    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final RecordingPort<ReplicateUnlocksUseCase> port = RecordingPort.of(ReplicateUnlocksUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.cargo.adapter.in.messaging.ResearchEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact completed(MessagePactBuilder builder, String researchId, PactDslJsonBody effect, String variant) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", researchId)
                        .stringMatcher("completedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z")
                        .minArrayLike("effects", 1, effect, 1))
                .toPact(builder, "research.ResearchCompleted v1: " + variant);
    }

    @Pact(consumer = CONSUMER)
    V4Pact cargoUnlocked(MessagePactBuilder builder) {
        return completed(builder, "GEN-CARGO-1",
                new PactDslJsonBody().stringMatcher("kind", "CARGO_UNLOCKED", "CARGO_UNLOCKED"), "cargo unlocked");
    }

    @Pact(consumer = CONSUMER)
    V4Pact cargoServiceUnlock(MessagePactBuilder builder) {
        return completed(builder, "CRG-SVC-PRIORITY_RAMP", new PactDslJsonBody()
                .stringMatcher("kind", "CARGO_SERVICE_UNLOCK", "CARGO_SERVICE_UNLOCK")
                .stringMatcher("ref", "[A-Z][A-Z_]*:(PREMIUM|BUDGET)", "PRIORITY_RAMP:PREMIUM"),
                "cargo service unlock");
    }

    @Test
    @PactTestFor(pactMethod = "cargoUnlocked")
    void cargoIsUnlocked(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        CargoUnlocksFact fact = port.only("researchCompleted", CargoUnlocksFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId()).hasToString(PLAYER);
        assertThat(fact.unlocks()).containsExactly(CargoUnlock.cargo(PlayerId.of(PLAYER), "GEN-CARGO-1",
                Instant.parse("2026-12-14T10:00:00Z")));
    }

    @Test
    @PactTestFor(pactMethod = "cargoServiceUnlock")
    void aCargoServiceIsUnlocked(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        CargoUnlocksFact fact = port.only("researchCompleted", CargoUnlocksFact.class);
        assertThat(fact.unlocks()).containsExactly(CargoUnlock.service(PlayerId.of(PLAYER),
                CargoServiceId.PRIORITY_RAMP, ServiceSide.PREMIUM, "CRG-SVC-PRIORITY_RAMP",
                Instant.parse("2026-12-14T10:00:00Z")));
    }
}
