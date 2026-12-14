package com.airlinemanager.staff.contract.pact;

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
import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.domain.model.AssetKind;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact staff-service ← fleet-service (round 10 brief, B4): {@code fleet.AircraftDelivered} v1 brings jobs
 * by its seats ({@code economy}, {@code business}, {@code first}); {@code fleet.AircraftSold} v1 removes them.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "fleet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class FleetEventsPactTest {

    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String AIRCRAFT = "cccccccc-dddd-eeee-ffff-000000000000";

    final RecordingPort<RecordAssetUseCase> port = RecordingPort.of(RecordAssetUseCase.class,
            RecordAssetUseCase.Outcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.staff.adapter.in.messaging.AircraftEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact aircraft(MessagePactBuilder builder, String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Aircraft", PLAYER).topic("fleet.aircraft.events.v1")
                .payload(payload).toPact(builder, eventType + " v1");
    }

    static PactDslJsonBody ids() {
        return new PactDslJsonBody().uuid("aircraftId", AIRCRAFT).uuid("playerId", PLAYER);
    }

    @Pact(consumer = "staff-service")
    V4Pact delivered(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftDelivered", ids()
                .integerType("economy", 150).integerType("business", 20).integerType("first", 0));
    }

    @Pact(consumer = "staff-service")
    V4Pact sold(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftSold", ids());
    }

    static void assertAsset(AssetFact fact, int jobs) {
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
        assertThat(fact.kind()).isEqualTo(AssetKind.AIRCRAFT);
        assertThat(fact.assetId()).isEqualTo(AIRCRAFT);
        assertThat(fact.jobs()).isEqualTo(jobs);
    }

    @Test
    @PactTestFor(pactMethod = "delivered")
    void aDeliveredAircraftBringsJobsByItsSeats(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        assertAsset(port.only("assetOpened", AssetFact.class), 10); // 3 + ceil((150 + 40) / 30)
    }

    @Test
    @PactTestFor(pactMethod = "sold")
    void aSoldAircraftRemovesItsJobs(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        assertAsset(port.only("assetRemoved", AssetFact.class), 0);
    }
}
