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
import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← network-service: {@code network.RouteOpened} v1 (with the round 7 market sizes,
 * and without them for routes from before round 7: size 5; {@code hubId} null for routes without a hub) and
 * {@code network.RouteClosed} v1.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "network-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class NetworkEventsPactTest {

    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    static final String HUB = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";

    final RecordingPort<ReplicateRoutesUseCase> replicate = RecordingPort.of(ReplicateRoutesUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.RouteEventsListener", replicate.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact route(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Route", PLAYER).topic("network.route.events.v1")
                .payload(payload);
    }

    static PactDslJsonBody opened() {
        return new PactDslJsonBody()
                .uuid("routeId", ROUTE)
                .uuid("playerId", PLAYER)
                .stringMatcher("from", "[A-Z]{3}", "CDG")
                .stringMatcher("to", "[A-Z]{3}", "JFK")
                .integerType("distanceKm", 5837L);
    }

    @Pact(consumer = "operations-service")
    V4Pact withMarketSizes(MessagePactBuilder builder) {
        return route("network.RouteOpened", opened()
                .uuid("hubId", HUB)
                .integerType("fromMarketSize", 9)
                .integerType("toMarketSize", 10))
                .toPact(builder, "network.RouteOpened v1: with market sizes");
    }

    @Pact(consumer = "operations-service")
    V4Pact withoutMarketSizes(MessagePactBuilder builder) {
        return route("network.RouteOpened", opened().uuid("hubId", HUB))
                .toPact(builder, "network.RouteOpened v1: without market sizes");
    }

    @Pact(consumer = "operations-service")
    V4Pact hubIdNull(MessagePactBuilder builder) {
        return route("network.RouteOpened", opened().nullValue("hubId"))
                .toPact(builder, "network.RouteOpened v1: hubId null");
    }

    @Pact(consumer = "operations-service")
    V4Pact routeClosed(MessagePactBuilder builder) {
        return route("network.RouteClosed", new PactDslJsonBody().uuid("routeId", ROUTE).uuid("playerId", PLAYER))
                .toPact(builder, "network.RouteClosed v1");
    }

    @Test
    @PactTestFor(pactMethod = "withMarketSizes")
    void anOpenedRouteIsReplicatedWithItsMarketSizes(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteOpenedFact fact = replicate.only("routeOpened", RouteOpenedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.hubId().value().toString()).isEqualTo(HUB);
        assertThat(fact.from().code()).isEqualTo("CDG");
        assertThat(fact.to().code()).isEqualTo("JFK");
        assertThat(fact.distanceKm()).isEqualTo(5837L);
        assertThat(fact.fromSize().value()).isEqualTo(9);
        assertThat(fact.toSize().value()).isEqualTo(10);
    }

    @Test
    @PactTestFor(pactMethod = "withoutMarketSizes")
    void aRouteWithoutMarketSizesGetsTheDefaultSize(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteOpenedFact fact = replicate.only("routeOpened", RouteOpenedFact.class);
        assertThat(fact.fromSize().value()).isEqualTo(5);
        assertThat(fact.toSize().value()).isEqualTo(5);
    }

    @Test
    @PactTestFor(pactMethod = "hubIdNull")
    void aRouteWithoutHubHasNoHub(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(replicate.only("routeOpened", RouteOpenedFact.class).hubId()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "routeClosed")
    void aClosedRouteIsClosed(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteClosedFact fact = replicate.only("routeClosed", RouteClosedFact.class);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
    }
}
