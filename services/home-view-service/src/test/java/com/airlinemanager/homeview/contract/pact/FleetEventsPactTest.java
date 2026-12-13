package com.airlinemanager.homeview.contract.pact;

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
import com.airlinemanager.homeview.application.port.in.FleetEventFact;
import com.airlinemanager.homeview.application.port.in.ProjectFleetUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← fleet-service: the five aircraft events behind the Home fleet counters; home-view
 * reads only {@code aircraftId} and {@code playerId} of each.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "fleet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class FleetEventsPactTest {

    static final String PLAYER = "cccccccc-dddd-eeee-ffff-000000000000";
    static final String AIRCRAFT = "dddddddd-eeee-ffff-0000-111111111111";
    static final Map<String, String> PORT_METHOD = Map.of(
            "fleet.AircraftDeliveryScheduled", "aircraftDeliveryScheduled",
            "fleet.AircraftDelivered", "aircraftDelivered",
            "fleet.AircraftAssigned", "aircraftAssigned",
            "fleet.AircraftUnassigned", "aircraftUnassigned",
            "fleet.AircraftSold", "aircraftSold");

    final RecordingPort<ProjectFleetUseCase> port = RecordingPort.of(ProjectFleetUseCase.class,
            ProjectionOutcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.FleetEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact aircraft(MessagePactBuilder builder, String eventType) {
        return EnvelopePact.event(eventType, 1).aggregate("Aircraft", PLAYER).topic("fleet.aircraft.events.v1")
                .payload(new PactDslJsonBody().uuid("aircraftId", AIRCRAFT).uuid("playerId", PLAYER))
                .toPact(builder, eventType + " v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact deliveryScheduled(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftDeliveryScheduled");
    }

    @Pact(consumer = "home-view-service")
    V4Pact delivered(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftDelivered");
    }

    @Pact(consumer = "home-view-service")
    V4Pact assigned(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftAssigned");
    }

    @Pact(consumer = "home-view-service")
    V4Pact unassigned(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftUnassigned");
    }

    @Pact(consumer = "home-view-service")
    V4Pact sold(MessagePactBuilder builder) {
        return aircraft(builder, "fleet.AircraftSold");
    }

    void deliverAndCheck(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        String eventType = message.getDescription().substring(0, message.getDescription().indexOf(" v1"));
        FleetEventFact fact = port.only(PORT_METHOD.get(eventType), FleetEventFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.aircraftId()).isEqualTo(UUID.fromString(AIRCRAFT));
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
    }

    @Test
    @PactTestFor(pactMethod = "deliveryScheduled")
    void aScheduledDeliveryCountsOnOrder(V4Interaction.AsynchronousMessage message) {
        deliverAndCheck(message);
    }

    @Test
    @PactTestFor(pactMethod = "delivered")
    void aDeliveryCountsAnAircraft(V4Interaction.AsynchronousMessage message) {
        deliverAndCheck(message);
    }

    @Test
    @PactTestFor(pactMethod = "assigned")
    void anAssignmentCountsAnAssignedAircraft(V4Interaction.AsynchronousMessage message) {
        deliverAndCheck(message);
    }

    @Test
    @PactTestFor(pactMethod = "unassigned")
    void anUnassignmentCountsAnUnassignedAircraft(V4Interaction.AsynchronousMessage message) {
        deliverAndCheck(message);
    }

    @Test
    @PactTestFor(pactMethod = "sold")
    void aSaleRemovesTheAircraft(V4Interaction.AsynchronousMessage message) {
        deliverAndCheck(message);
    }
}
