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
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RouteClosedFact;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftFromClosedRouteUseCase;
import com.airlinemanager.fleet.domain.model.RouteId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact fleet-service ← network-service: {@code network.RouteOpened} v1 replicates the route (endpoints,
 * distance) and {@code network.RouteClosed} v1 closes it and unassigns its aircraft.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "network-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class NetworkEventsPactTest {

    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    final RecordingPort<ReplicateRoutesUseCase> replicate = RecordingPort.of(ReplicateRoutesUseCase.class, null);
    final RecordingPort<UnassignAircraftFromClosedRouteUseCase> unassign =
            RecordingPort.of(UnassignAircraftFromClosedRouteUseCase.class, 0);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.fleet.adapter.in.messaging.RouteEventsListener", replicate.port(), unassign.port(),
            PackagePrivate.construct("com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact route(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Route", PLAYER).topic("network.route.events.v1")
                .payload(payload);
    }

    @Pact(consumer = "fleet-service")
    V4Pact routeOpened(MessagePactBuilder builder) {
        return route("network.RouteOpened", new PactDslJsonBody()
                .uuid("routeId", ROUTE)
                .uuid("playerId", PLAYER)
                .stringMatcher("from", "[A-Z]{3}", "CDG")
                .stringMatcher("to", "[A-Z]{3}", "JFK")
                .integerType("distanceKm", 5837L))
                .toPact(builder, "network.RouteOpened v1");
    }

    @Pact(consumer = "fleet-service")
    V4Pact routeClosed(MessagePactBuilder builder) {
        return route("network.RouteClosed", new PactDslJsonBody().uuid("routeId", ROUTE).uuid("playerId", PLAYER))
                .toPact(builder, "network.RouteClosed v1");
    }

    @Test
    @PactTestFor(pactMethod = "routeOpened")
    void anOpenedRouteIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteOpenedFact fact = replicate.only("routeOpened", RouteOpenedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.from().code()).isEqualTo("CDG");
        assertThat(fact.to().code()).isEqualTo("JFK");
        assertThat(fact.distanceKm()).isEqualTo(5837L);
    }

    @Test
    @PactTestFor(pactMethod = "routeClosed")
    void aClosedRouteIsClosedAndItsAircraftUnassigned(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteClosedFact fact = replicate.only("routeClosed", RouteClosedFact.class);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(unassign.only("unassignAll", RouteId.class).value().toString()).isEqualTo(ROUTE);
    }
}
