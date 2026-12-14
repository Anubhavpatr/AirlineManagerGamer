package com.airlinemanager.fleet.contract.pact;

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
import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact fleet-service ← research-service (round 9 brief P-c): {@code research.ResearchCompleted} v1,
 * which fleet reads for {@code AIRCRAFT_UNLOCK} effects (ADR 0028) and, since round 11 (brief F-d, ADR 0039),
 * {@code PURCHASE_DISCOUNT_CAP_BP} effects (no ref read; {@code value} = the new total cap, an integer). Each example goes through the real
 * {@code ResearchEventsListener} with a fake {@link UnlockModelsUseCase}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String CONSUMER = "fleet-service";
    static final String TOPIC = "research.research.events.v1";
    static final String EVENT = "research.ResearchCompleted";
    static final String PLAYER = "11111111-2222-3333-4444-555555555555";
    static final String LISTENER = "com.airlinemanager.fleet.adapter.in.messaging.ResearchEventsListener";
    static final String READER = "com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader";

    final List<ResearchCompletedFact> facts = new ArrayList<>();
    final Object listener = PackagePrivate.construct(LISTENER, (UnlockModelsUseCase) fact -> {
        facts.add(fact);
        return new UnlockModelsUseCase.Outcome(false, fact.unlockedModelRefs().size(), 0);
    }, PackagePrivate.construct(READER, ContractJson.bootObjectMapper()));

    static EnvelopePact researchCompleted(PactDslJsonBody payload) {
        return EnvelopePact.event(EVENT, 1).aggregate("PlayerResearch", PLAYER).topic(TOPIC).payload(payload);
    }

    static PactDslJsonBody payload(String researchId, PactDslJsonBody effect) {
        return new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringType("researchId", researchId)
                .minArrayLike("effects", 1, effect, 1);
    }

    @Pact(consumer = CONSUMER)
    V4Pact aircraftUnlock(MessagePactBuilder builder) {
        return researchCompleted(payload("AIR-MR-170", new PactDslJsonBody()
                .stringMatcher("kind", "AIRCRAFT_UNLOCK", "AIRCRAFT_UNLOCK")
                .stringType("ref", "MR-170")))
                .toPact(builder, EVENT + " v1: aircraft unlock");
    }

    @Pact(consumer = CONSUMER)
    V4Pact noAircraftEffect(MessagePactBuilder builder) {
        return researchCompleted(payload("GEN-TEAM-1", new PactDslJsonBody()
                .stringMatcher("kind", "AUDIT_DISCOUNT_PERCENT", "AUDIT_DISCOUNT_PERCENT")))
                .toPact(builder, EVENT + " v1: no aircraft effect");
    }

    @Pact(consumer = CONSUMER)
    V4Pact unknownKind(MessagePactBuilder builder) {
        return researchCompleted(payload("GEN-CARGO-1", new PactDslJsonBody()
                .stringType("kind", "CARGO_UNLOCKED")))
                .toPact(builder, EVENT + " v1: unknown kind");
    }

    @Pact(consumer = CONSUMER)
    V4Pact purchaseDiscountCap(MessagePactBuilder builder) {
        return researchCompleted(payload("GEN-FLEET-1", new PactDslJsonBody()
                .stringMatcher("kind", "PURCHASE_DISCOUNT_CAP_BP", "PURCHASE_DISCOUNT_CAP_BP")
                .integerType("value", 800)))
                .toPact(builder, EVENT + " v1: purchase discount cap");
    }

    @Test
    @PactTestFor(pactMethod = "purchaseDiscountCap")
    void aPurchaseDiscountCapRaisesTheCap(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(facts).singleElement().satisfies(fact -> {
            assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
            assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
            assertThat(fact.researchId()).isEqualTo("GEN-FLEET-1");
            assertThat(fact.unlockedModelRefs()).isEmpty();
            assertThat(fact.discountCapBp()).isEqualTo(800);
        });
    }

    @Test
    @PactTestFor(pactMethod = "aircraftUnlock")
    void anAircraftUnlockUnlocksTheModel(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(facts).singleElement().satisfies(fact -> {
            assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
            assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
            assertThat(fact.researchId()).isEqualTo("AIR-MR-170");
            assertThat(fact.unlockedModelRefs()).containsExactly("MR-170");
        });
    }

    @Test
    @PactTestFor(pactMethod = "noAircraftEffect")
    void aResearchWithoutAircraftEffectUnlocksNothing(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(facts).isEmpty();
    }

    @Test
    @PactTestFor(pactMethod = "unknownKind")
    void anUnknownEffectKindIsIgnored(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(facts).isEmpty();
    }
}
