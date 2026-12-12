package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.fleet.application.port.in.GameWorldStartedFact;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RouteClosedFact;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parsing and filtering of the three listeners, without Kafka or Spring. */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();
    final List<RouteId> unassigned = new ArrayList<>();

    final WalletEventsListener wallet = new WalletEventsListener(c -> {
        calls.add(c);
        return HandleWalletAnswerUseCase.Outcome.DELIVERY_SCHEDULED;
    }, reader);
    final RouteEventsListener routes = new RouteEventsListener(new ReplicateRoutesUseCase() {
        @Override
        public Outcome routeOpened(RouteOpenedFact fact) {
            calls.add(fact);
            return Outcome.APPLIED;
        }

        @Override
        public Outcome routeClosed(RouteClosedFact fact) {
            calls.add(fact);
            return Outcome.APPLIED;
        }
    }, routeId -> {
        unassigned.add(routeId);
        return 1;
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        calls.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);

    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    final String request = UUID.randomUUID().toString();
    final String route = UUID.randomUUID().toString();

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"test","futureField":1,"payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> record(String topic, String value) {
        return new ConsumerRecord<>(topic, 0, 0L, "key", value);
    }

    @Test
    void walletAnswers() throws Exception {
        wallet.onWalletEvent(record("w", envelope("wallet.WalletDebited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\",\"amount\":5}".formatted(player, request))));
        wallet.onWalletEvent(record("w", envelope("wallet.WalletDebitRejected", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\",\"rejectionCode\":\"wallet.insufficient_funds\"}"
                        .formatted(player, request))));
        wallet.onWalletEvent(record("w", envelope("wallet.WalletCredited", 1, "{}")));

        assertThat(calls).containsExactly(
                WalletAnswerCommand.debited(eventId, RequestId.of(request), PlayerId.of(player)),
                WalletAnswerCommand.rejected(eventId, RequestId.of(request), PlayerId.of(player),
                        new CancelReason("wallet.insufficient_funds")));
    }

    @Test
    void badWalletRecordsAreUnprocessable() {
        assertThatThrownBy(() -> wallet.onWalletEvent(record("w", envelope("wallet.WalletDebited", 2, "{}"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> wallet.onWalletEvent(record("w", envelope("wallet.WalletDebitRejected", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\"}".formatted(player, request)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> wallet.onWalletEvent(record("w", envelope("wallet.WalletDebited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"nope\"}".formatted(player)))))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void routeEventsFeedTheReplicaAndClosedRoutesUnassign() throws Exception {
        routes.onRouteEvent(record("r", envelope("network.RouteOpened", 1, """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","fromLat":25.25,"fromLon":55.36,
                 "toLat":51.47,"toLon":-0.45,"distanceKm":5479}""".formatted(route, player))));
        routes.onRouteEvent(record("r", envelope("network.RouteOpeningRequested", 1, "{}")));
        routes.onRouteEvent(record("r", envelope("network.RouteClosed", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(route, player))));

        assertThat(calls).containsExactly(
                new RouteOpenedFact(eventId, RouteId.of(route), PlayerId.of(player), new Iata("DXB"), new Iata("LHR"),
                        5479),
                new RouteClosedFact(eventId, RouteId.of(route), PlayerId.of(player)));
        assertThat(unassigned).containsExactly(RouteId.of(route));
        assertThatThrownBy(() -> routes.onRouteEvent(record("r", envelope("network.RouteOpened", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\",\"from\":\"DXB\",\"to\":\"LHR\"}".formatted(route, player)))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void gameWorldStartedIsCached() throws Exception {
        world.onWorldEvent(record("x", envelope("world.GameWorldStarted", 1,
                "{\"worldId\":\"main\",\"gameEpoch\":\"2066-01-01T00:00:00Z\",\"startedAt\":\"2026-12-11T04:00:00Z\",\"speed\":60}")));
        world.onWorldEvent(record("x", envelope("world.SomethingElse", 1, "{}")));

        assertThat(calls).containsExactly(new GameWorldStartedFact(eventId, Instant.parse("2026-12-11T04:14:51Z"),
                Instant.parse("2066-01-01T00:00:00Z"), Instant.parse("2026-12-11T04:00:00Z"), 60));
        assertThatThrownBy(() -> world.onWorldEvent(record("x", envelope("world.GameWorldStarted", 1,
                "{\"gameEpoch\":\"bad\",\"startedAt\":\"2026-12-11T04:00:00Z\",\"speed\":60}"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> world.onWorldEvent(record("x", envelope("world.GameWorldStarted", 1,
                "{\"gameEpoch\":\"2066-01-01T00:00:00Z\",\"startedAt\":\"2026-12-11T04:00:00Z\",\"speed\":0}"))))
                .isInstanceOf(UnprocessableEventException.class);
    }
}
