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
import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.RouteClosedFact;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact cargo-service ← network-service (round 13 brief C-f): {@code network.RouteOpened} v1 with and without
 * market sizes (a missing one counts as 5) and {@code network.RouteClosed} v1.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "network-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class NetworkEventsPactTest {

    static final String CONSUMER = "cargo-service";
    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    final RecordingPort<ReplicateRoutesUseCase> replicate = RecordingPort.of(ReplicateRoutesUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.cargo.adapter.in.messaging.RouteEventsListener", replicate.port(),
            PackagePrivate.construct("com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader",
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

    @Pact(consumer = CONSUMER)
    V4Pact withMarketSizes(MessagePactBuilder builder) {
        return route("network.RouteOpened", opened().integerType("fromMarketSize", 9).integerType("toMarketSize", 10))
                .toPact(builder, "network.RouteOpened v1: with market sizes");
    }

    @Pact(consumer = CONSUMER)
    V4Pact withoutMarketSizes(MessagePactBuilder builder) {
        return route("network.RouteOpened", opened()).toPact(builder, "network.RouteOpened v1: without market sizes");
    }

    @Pact(consumer = CONSUMER)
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
        assertThat(fact.routeId()).hasToString(ROUTE);
        assertThat(fact.playerId()).hasToString(PLAYER);
        assertThat(fact.from()).hasToString("CDG");
        assertThat(fact.to()).hasToString("JFK");
        assertThat(fact.terms()).isEqualTo(new CargoTerms(5837, new MarketSize(9), new MarketSize(10)));
    }

    @Test
    @PactTestFor(pactMethod = "withoutMarketSizes")
    void aRouteWithoutMarketSizesGetsTheDefaultSize(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteOpenedFact fact = replicate.only("routeOpened", RouteOpenedFact.class);
        assertThat(fact.terms()).isEqualTo(new CargoTerms(5837, new MarketSize(5), new MarketSize(5)));
    }

    @Test
    @PactTestFor(pactMethod = "routeClosed")
    void aClosedRouteIsClosed(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        RouteClosedFact fact = replicate.only("routeClosed", RouteClosedFact.class);
        assertThat(fact.routeId()).hasToString(ROUTE);
        assertThat(fact.playerId()).hasToString(PLAYER);
    }
}
