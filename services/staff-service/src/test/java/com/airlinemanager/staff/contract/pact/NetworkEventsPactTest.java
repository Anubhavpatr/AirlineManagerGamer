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
 * Consumer pact staff-service ← network-service (round 10 brief, B4): {@code network.HubOpened} v1 (25 jobs),
 * {@code network.RouteOpened} v1 (jobs by {@code distanceKm}) and {@code network.RouteClosed} v1.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "network-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class NetworkEventsPactTest {

    static final String PLAYER = "99999999-aaaa-bbbb-cccc-dddddddddddd";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    static final String HUB = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";

    final RecordingPort<RecordAssetUseCase> port = RecordingPort.of(RecordAssetUseCase.class,
            RecordAssetUseCase.Outcome.APPLIED);
    final Object reader = PackagePrivate.construct("com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader",
            ContractJson.bootObjectMapper());
    final Object hubs = PackagePrivate.construct("com.airlinemanager.staff.adapter.in.messaging.HubEventsListener",
            port.port(), reader);
    final Object routes = PackagePrivate.construct(
            "com.airlinemanager.staff.adapter.in.messaging.RouteEventsListener", port.port(), reader);

    static V4Pact route(MessagePactBuilder builder, String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Route", PLAYER).topic("network.route.events.v1")
                .payload(payload).toPact(builder, eventType + " v1");
    }

    @Pact(consumer = "staff-service")
    V4Pact hubOpened(MessagePactBuilder builder) {
        return EnvelopePact.event("network.HubOpened", 1).aggregate("Hub", PLAYER).topic("network.hub.events.v1")
                .payload(new PactDslJsonBody().uuid("hubId", HUB).uuid("playerId", PLAYER))
                .toPact(builder, "network.HubOpened v1");
    }

    @Pact(consumer = "staff-service")
    V4Pact routeOpened(MessagePactBuilder builder) {
        return route(builder, "network.RouteOpened", new PactDslJsonBody()
                .uuid("routeId", ROUTE).uuid("playerId", PLAYER).integerType("distanceKm", 5837L));
    }

    @Pact(consumer = "staff-service")
    V4Pact routeClosed(MessagePactBuilder builder) {
        return route(builder, "network.RouteClosed", new PactDslJsonBody().uuid("routeId", ROUTE)
                .uuid("playerId", PLAYER));
    }

    static void assertAsset(AssetFact fact, AssetKind kind, String assetId, int jobs) {
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
        assertThat(fact.kind()).isEqualTo(kind);
        assertThat(fact.assetId()).isEqualTo(assetId);
        assertThat(fact.jobs()).isEqualTo(jobs);
    }

    @Test
    @PactTestFor(pactMethod = "hubOpened")
    void aHubBrings25Jobs(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(hubs, KafkaRecords.of(message));
        assertAsset(port.only("assetOpened", AssetFact.class), AssetKind.HUB, HUB, 25);
    }

    @Test
    @PactTestFor(pactMethod = "routeOpened")
    void aRouteBringsJobsByDistance(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(routes, KafkaRecords.of(message));
        assertAsset(port.only("assetOpened", AssetFact.class), AssetKind.ROUTE, ROUTE, 9); // 6 + floor(5837 / 1500)
    }

    @Test
    @PactTestFor(pactMethod = "routeClosed")
    void aClosedRouteRemovesItsJobs(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(routes, KafkaRecords.of(message));
        assertAsset(port.only("assetRemoved", AssetFact.class), AssetKind.ROUTE, ROUTE, 0);
    }
}
