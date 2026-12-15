package com.airlinemanager.operations.contract.pact;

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
import au.com.dius.pact.consumer.dsl.PactDslJsonRootValue;
import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← fleet-service: {@code fleet.AircraftAssigned} v1 with the full supply fields
 * (seats, cruise speed, distance, departures: a flown segment) and without them (an event from before round 7: no
 * segment), {@code fleet.AircraftUnassigned} v1, and (round 13) a freighter's assignment, which is ignored.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "fleet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class FleetEventsPactTest {

    static final String PLAYER = "cccccccc-dddd-eeee-ffff-000000000000";
    static final String AIRCRAFT = "dddddddd-eeee-ffff-0000-111111111111";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    final RecordingPort<ReplicateFlownAircraftUseCase> replicate =
            RecordingPort.of(ReplicateFlownAircraftUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.AircraftEventsListener", replicate.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact aircraft(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Aircraft", PLAYER).topic("fleet.aircraft.events.v1")
                .payload(payload);
    }

    static PactDslJsonBody ids() {
        return new PactDslJsonBody().uuid("aircraftId", AIRCRAFT).uuid("playerId", PLAYER).uuid("routeId", ROUTE);
    }

    @Pact(consumer = "operations-service")
    V4Pact assignedWithSupply(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftAssigned", ids()
                .integerType("economy", 150)
                .integerType("business", 20)
                .integerType("first", 0)
                .integerType("cruiseKmh", 850)
                .integerType("distanceKm", 5837L)
                .minArrayLike("departures", 1, PactDslJsonRootValue.integerType(480), 1))
                .toPact(builder, "fleet.AircraftAssigned v1: full supply fields");
    }

    @Pact(consumer = "operations-service")
    V4Pact assignedWithoutSupply(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftAssigned", ids())
                .toPact(builder, "fleet.AircraftAssigned v1: a field missing");
    }

    /** Round 13 (U-d): {@code cargoTonnes} above 0 marks a freighter. */
    @Pact(consumer = "operations-service")
    V4Pact assignedFreighter(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftAssigned", ids().integerMatching("cargoTonnes", "[1-9][0-9]*", 60))
                .toPact(builder, "fleet.AircraftAssigned v1: freighter");
    }

    @Pact(consumer = "operations-service")
    V4Pact unassigned(MessagePactBuilder builder) {
        return aircraft("fleet.AircraftUnassigned", ids()).toPact(builder, "fleet.AircraftUnassigned v1");
    }

    @Test
    @PactTestFor(pactMethod = "assignedWithSupply")
    void anAssignmentWithItsSupplyOpensASegment(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        AircraftAssignedFact fact = replicate.only("aircraftAssigned", AircraftAssignedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.aircraftId().value().toString()).isEqualTo(AIRCRAFT);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.supply()).isNotNull();
        assertThat(fact.supply().seats().economy()).isEqualTo(150);
        assertThat(fact.supply().seats().business()).isEqualTo(20);
        assertThat(fact.supply().seats().first()).isZero();
        assertThat(fact.supply().cabinUnits()).isEqualTo(190);
        assertThat(fact.supply().cruiseKmh()).isEqualTo(850);
        assertThat(fact.supply().distanceKm()).isEqualTo(5837L);
        assertThat(fact.supply().departures().perWeek()).isEqualTo(1);
    }

    @Test
    @PactTestFor(pactMethod = "assignedWithoutSupply")
    void anAssignmentWithoutSupplyOpensNoSegment(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        AircraftAssignedFact fact = replicate.only("aircraftAssigned", AircraftAssignedFact.class);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.supply()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "assignedFreighter")
    void aFreighterIsIgnored(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        replicate.assertNoCall();
    }

    @Test
    @PactTestFor(pactMethod = "unassigned")
    void anUnassignmentIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        AircraftUnassignedFact fact = replicate.only("aircraftUnassigned", AircraftUnassignedFact.class);
        assertThat(fact.aircraftId().value().toString()).isEqualTo(AIRCRAFT);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
    }
}
