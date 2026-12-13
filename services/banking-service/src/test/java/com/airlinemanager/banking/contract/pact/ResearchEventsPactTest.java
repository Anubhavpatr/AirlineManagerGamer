package com.airlinemanager.banking.contract.pact;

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
import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact banking-service ← research-service: {@code research.ResearchCompleted} v1 with a {@code BANK_UNLOCK}
 * effect ({@code ref} = bankId) unlocks the bank for the player (round 8, ADR 0027).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final RecordingPort<ReplicateUnlockedBanksUseCase> port = RecordingPort.of(ReplicateUnlockedBanksUseCase.class,
            null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.banking.adapter.in.messaging.ResearchEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.banking.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "banking-service")
    V4Pact bankUnlock(MessagePactBuilder builder) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", "GEN-BANK-1")
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", "BANK_UNLOCK", "BANK_UNLOCK")
                                .stringType("ref", "HARBOUR"), 1))
                .toPact(builder, "research.ResearchCompleted v1: bank unlock");
    }

    @Test
    @PactTestFor(pactMethod = "bankUnlock")
    void aBankUnlockReachesTheUseCase(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        ResearchCompletedFact fact = port.only("researchCompleted", ResearchCompletedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.researchId()).isEqualTo("GEN-BANK-1");
        assertThat(fact.effects()).singleElement().satisfies(effect -> {
            assertThat(effect.kind()).isEqualTo("BANK_UNLOCK");
            assertThat(effect.ref()).isEqualTo("HARBOUR");
        });
    }
}
