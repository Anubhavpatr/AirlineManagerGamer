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
import com.airlinemanager.homeview.application.port.in.HubOpenedFact;
import com.airlinemanager.homeview.application.port.in.ProjectHubUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectRouteUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RouteClosedFact;
import com.airlinemanager.homeview.application.port.in.RouteOpenedFact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← network-service: {@code network.RouteOpened} v1 (endpoints with coordinates for
 * the Home map), {@code network.RouteClosed} v1 and {@code network.HubOpened} v1. {@code network.HubPurchaseCancelled}
 * is not handled by home-view (its {@code HubEventsListener} handles {@code HubOpened} only), so it has no interaction.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "network-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class NetworkEventsPactTest {

    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    static final String HUB = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";

    final RecordingPort<ProjectRouteUseCase> routes = RecordingPort.of(ProjectRouteUseCase.class,
            ProjectionOutcome.APPLIED);
    final RecordingPort<ProjectHubUseCase> hubs = RecordingPort.of(ProjectHubUseCase.class, ProjectionOutcome.APPLIED);
    final Object reader = PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
            ContractJson.bootObjectMapper());
    final Object routeListener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.RouteEventsListener", routes.port(), reader);
    final Object hubListener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.HubEventsListener", hubs.port(), reader);

    @Pact(consumer = "home-view-service")
    V4Pact routeOpened(MessagePactBuilder builder) {
        return EnvelopePact.event("network.RouteOpened", 1).aggregate("Route", PLAYER)
                .topic("network.route.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("routeId", ROUTE)
                        .uuid("playerId", PLAYER)
                        .stringMatcher("from", "[A-Z]{3}", "CDG")
                        .stringMatcher("to", "[A-Z]{3}", "JFK")
                        .numberType("fromLat", 49.0097)
                        .numberType("fromLon", 2.5479)
                        .numberType("toLat", 40.6413)
                        .numberType("toLon", -73.7781))
                .toPact(builder, "network.RouteOpened v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact routeClosed(MessagePactBuilder builder) {
        return EnvelopePact.event("network.RouteClosed", 1).aggregate("Route", PLAYER)
                .topic("network.route.events.v1")
                .payload(new PactDslJsonBody().uuid("routeId", ROUTE).uuid("playerId", PLAYER))
                .toPact(builder, "network.RouteClosed v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact hubOpened(MessagePactBuilder builder) {
        return EnvelopePact.event("network.HubOpened", 1).aggregate("Hub", PLAYER)
                .topic("network.hub.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("hubId", HUB)
                        .uuid("playerId", PLAYER)
                        .stringMatcher("iata", "[A-Z]{3}", "CDG")
                        .numberType("latitude", 49.0097)
                        .numberType("longitude", 2.5479))
                .toPact(builder, "network.HubOpened v1");
    }

    @Test
    @PactTestFor(pactMethod = "routeOpened")
    void anOpenedRouteIsDrawnOnTheMap(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(routeListener, KafkaRecords.of(message));

        RouteOpenedFact fact = routes.only("routeOpened", RouteOpenedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.route().id().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.route().playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.route().from().code()).isEqualTo("CDG");
        assertThat(fact.route().to().code()).isEqualTo("JFK");
        assertThat(fact.route().fromPosition().lat()).isEqualTo(49.0097);
        assertThat(fact.route().fromPosition().lon()).isEqualTo(2.5479);
        assertThat(fact.route().toPosition().lat()).isEqualTo(40.6413);
        assertThat(fact.route().toPosition().lon()).isEqualTo(-73.7781);
    }

    @Test
    @PactTestFor(pactMethod = "routeClosed")
    void aClosedRouteLeavesTheMap(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(routeListener, KafkaRecords.of(message));

        RouteClosedFact fact = routes.only("routeClosed", RouteClosedFact.class);
        assertThat(fact.routeId().value().toString()).isEqualTo(ROUTE);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
    }

    @Test
    @PactTestFor(pactMethod = "hubOpened")
    void anOpenedHubIsShown(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(hubListener, KafkaRecords.of(message));

        HubOpenedFact fact = hubs.only("hubOpened", HubOpenedFact.class);
        assertThat(fact.hub().id().value().toString()).isEqualTo(HUB);
        assertThat(fact.hub().playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.hub().iata().code()).isEqualTo("CDG");
        assertThat(fact.hub().position().lat()).isEqualTo(49.0097);
        assertThat(fact.hub().position().lon()).isEqualTo(2.5479);
    }
}
