package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.application.port.in.ProjectRouteUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RouteClosedFact;
import com.airlinemanager.homeview.application.port.in.RouteOpenedFact;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parsing of the frozen {@code network.route.events.v1} contract, without Kafka or Spring. */
class RouteEventsListenerTest {

    final List<RouteOpenedFact> opened = new ArrayList<>();
    final List<RouteClosedFact> closed = new ArrayList<>();
    final ProjectRouteUseCase projectRoute = new ProjectRouteUseCase() {
        @Override
        public ProjectionOutcome routeOpened(RouteOpenedFact fact) {
            opened.add(fact);
            return ProjectionOutcome.APPLIED;
        }

        @Override
        public ProjectionOutcome routeClosed(RouteClosedFact fact) {
            closed.add(fact);
            return ProjectionOutcome.APPLIED;
        }
    };
    final RouteEventsListener listener = new RouteEventsListener(projectRoute,
            new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String routeId = UUID.randomUUID().toString();
    final String playerId = UUID.randomUUID().toString();

    String event(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Route","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"network-service","payload":%s}
                """.formatted(eventId, type, version, routeId, payload);
    }

    String routeOpened(String from, String fromLat) {
        return """
                {"routeId":"%s","playerId":"%s","from":"%s","to":"LHR","fromLat":%s,"fromLon":55.3657,
                 "toLat":51.47,"toLon":-0.4543,"distanceKm":5479,"futureField":true}"""
                .formatted(routeId, playerId, from, fromLat);
    }

    void receive(String value) throws JsonProcessingException {
        listener.onRouteEvent(new ConsumerRecord<>(NetworkEvents.ROUTE_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void routeOpenedBecomesARouteOnTheGlobe() throws Exception {
        receive(event("network.RouteOpened", 1, routeOpened("DXB", "25.2532")));

        assertThat(closed).isEmpty();
        assertThat(opened).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.occurredAt()).isEqualTo(Instant.parse("2026-12-11T04:14:51Z"));
            assertThat(f.route().id().toString()).isEqualTo(routeId);
            assertThat(f.route().playerId().toString()).isEqualTo(playerId);
            assertThat(f.route().from().code()).isEqualTo("DXB");
            assertThat(f.route().to().code()).isEqualTo("LHR");
            assertThat(f.route().fromPosition()).isEqualTo(new Coordinates(25.2532, 55.3657));
            assertThat(f.route().toPosition()).isEqualTo(new Coordinates(51.47, -0.4543));
        });
    }

    @Test
    void wholeNumberCoordinatesAreAccepted() throws Exception {
        receive(event("network.RouteOpened", 1, routeOpened("DXB", "25")));

        assertThat(opened).singleElement().satisfies(f -> assertThat(f.route().fromPosition().lat()).isEqualTo(25.0));
    }

    @Test
    void routeClosedRemovesTheRoute() throws Exception {
        receive(event("network.RouteClosed", 1, """
                {"routeId":"%s","playerId":"%s"}""".formatted(routeId, playerId)));

        assertThat(opened).isEmpty();
        assertThat(closed).singleElement().satisfies(f -> {
            assertThat(f.routeId().toString()).isEqualTo(routeId);
            assertThat(f.playerId().toString()).isEqualTo(playerId);
        });
    }

    @Test
    void otherRouteEventsAreIgnored() throws Exception {
        receive(event("network.RouteOpeningRequested", 1, "{\"routeId\":\"%s\"}".formatted(routeId)));
        receive(event("network.RouteOpeningCancelled", 1, "{\"routeId\":\"%s\"}".formatted(routeId)));
        receive(event("network.SomethingNew", 7, "{}"));

        assertThat(opened).isEmpty();
        assertThat(closed).isEmpty();
    }

    @Test
    void anUnknownVersionIsUnprocessable() {
        assertThatThrownBy(() -> receive(event("network.RouteOpened", 2, routeOpened("DXB", "25.2532"))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void badPayloadsAreNotRetryable() {
        assertThatThrownBy(() -> receive(event("network.RouteOpened", 1, routeOpened("DXB", "null"))))
                .isInstanceOf(UnprocessableEventException.class).hasMessageContaining("fromLat");
        assertThatThrownBy(() -> receive(event("network.RouteOpened", 1, routeOpened("dxb", "25.2532"))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("network.RouteOpened", 1, routeOpened("DXB", "91"))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("network.RouteClosed", 1, "{\"routeId\":\"x\",\"playerId\":\"%s\"}"
                .formatted(playerId)))).isInstanceOf(InvariantViolationException.class);
        assertThat(opened).isEmpty();
        assertThat(closed).isEmpty();
    }
}
