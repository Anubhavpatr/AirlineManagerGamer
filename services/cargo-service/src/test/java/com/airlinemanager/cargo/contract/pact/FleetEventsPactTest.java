package com.airlinemanager.cargo.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslJsonRootValue;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.cargo.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.cargo.application.port.in.FreighterAssignedFact;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact cargo-service ← fleet-service (round 13 brief C-f): {@code fleet.AircraftAssigned} v1 of a freighter
 * ({@code cargoTonnes} > 0) and {@code fleet.AircraftUnassigned} v1.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "fleet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class FleetEventsPactTest {

    static final String CONSUMER = "cargo-service";
    static final String PLAYER = "cccccccc-dddd-eeee-ffff-000000000000";
    static final String AIRCRAFT = "dddddddd-eeee-ffff-0000-111111111111";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    /** At least 1: with 0 the provider would show a passenger aircraft, which cargo ignores. */
    static final String POSITIVE = "[1-9]\\d*";

    final RecordingPort<ReplicateFreightersUseCase> replicate =
            RecordingPort.of(ReplicateFreightersUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.cargo.adapter.in.messaging.AircraftEventsListener", replicate.port(),
            PackagePrivate.construct("com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact aircraft(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Aircraft", PLAYER).topic("fleet.aircraft.events.v1")
                .payload(payload);
    }

    @Pact(consumer = CONSUMER)
    V4Pact freighterAssigned(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftAssigned", new PactDslJsonBody()
                .uuid("aircraftId", AIRCRAFT)
                .uuid("playerId", PLAYER)
                .uuid("routeId", ROUTE)
                .integerMatching("cargoTonnes", POSITIVE, 60)
                .integerType("roundTripMinutes", 1020)
                .minArrayLike("departures", 1, PactDslJsonRootValue.integerType(480), 1))
                .toPact(builder, "fleet.AircraftAssigned v1: freighter");
    }

    @Pact(consumer = CONSUMER)
    V4Pact unassigned(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftUnassigned", new PactDslJsonBody().uuid("aircraftId", AIRCRAFT))
                .toPact(builder, "fleet.AircraftUnassigned v1");
    }

    @Test
    @PactTestFor(pactMethod = "freighterAssigned")
    void aFreighterAssignmentIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        FreighterAssignedFact fact = replicate.only("freighterAssigned", FreighterAssignedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.aircraftId()).hasToString(AIRCRAFT);
        assertThat(fact.playerId()).hasToString(PLAYER);
        assertThat(fact.routeId()).hasToString(ROUTE);
        assertThat(fact.cargoTonnes()).isEqualTo(60);
        assertThat(fact.roundTripMinutes()).isEqualTo(1020);
        assertThat(fact.departures().minutes()).containsExactly(480);
    }

    @Test
    @PactTestFor(pactMethod = "unassigned")
    void anUnassignmentIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        AircraftUnassignedFact fact = replicate.only("aircraftUnassigned", AircraftUnassignedFact.class);
        assertThat(fact.aircraftId()).hasToString(AIRCRAFT);
    }
}
