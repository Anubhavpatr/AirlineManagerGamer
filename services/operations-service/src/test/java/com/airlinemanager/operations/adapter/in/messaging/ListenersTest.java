package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.operations.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.operations.application.port.in.GameWorldStartedFact;
import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.domain.model.HubId;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.Seats;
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

/**
 * Parsing and filtering of the four listeners, without Kafka or Spring, with payloads in the shapes the
 * producers publish: with and without the round 7 fields.
 */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();

    final RouteEventsListener routes = new RouteEventsListener(new ReplicateRoutesUseCase() {
        @Override
        public Outcome routeOpened(RouteOpenedFact fact) {
            calls.add(fact);
            return Outcome.OPENED;
        }

        @Override
        public Outcome routeClosed(RouteClosedFact fact) {
            calls.add(fact);
            return Outcome.CLOSED;
        }
    }, reader);
    final AircraftEventsListener aircraft = new AircraftEventsListener(new ReplicateFlownAircraftUseCase() {
        @Override
        public Outcome aircraftAssigned(AircraftAssignedFact fact) {
            calls.add(fact);
            return Outcome.OPENED;
        }

        @Override
        public Outcome aircraftUnassigned(AircraftUnassignedFact fact) {
            calls.add(fact);
            return Outcome.CLOSED;
        }
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        calls.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);
    final WalletEventsListener wallet = new WalletEventsListener(c -> {
        calls.add(c);
        return HandleWalletAnswerUseCase.Outcome.DAY_SETTLED;
    }, reader);

    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    final String route = UUID.randomUUID().toString();
    final String hub = UUID.randomUUID().toString();
    final String plane = UUID.randomUUID().toString();
    final String request = UUID.randomUUID().toString();
    static final Instant OCCURRED = Instant.parse("2026-12-11T04:14:51Z");

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"test","futureField":1,"payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    // --- network.route.events.v1 -------------------------------------------------------------------

    String routeOpened(String extra) {
        return """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","fromLat":25.25,"fromLon":55.36,
                 "toLat":51.47,"toLon":-0.45,"distanceKm":5479,"hubId":"%s"%s}""".formatted(route, player, hub, extra);
    }

    @Test
    void routeOpenedWithMarketSizes() throws Exception {
        routes.onRouteEvent(record(envelope("network.RouteOpened", 1,
                routeOpened(",\"fromMarketSize\":9,\"toMarketSize\":10"))));

        assertThat(calls).containsExactly(new RouteOpenedFact(eventId, OCCURRED, RouteId.of(route), PlayerId.of(player),
                HubId.of(hub), new Iata("DXB"), new Iata("LHR"), 5479, new MarketSize(9), new MarketSize(10)));
    }

    @Test
    void routeOpenedFromBeforeRound7CountsSizeFive() throws Exception {
        routes.onRouteEvent(record(envelope("network.RouteOpened", 1, routeOpened(""))));

        RouteOpenedFact fact = (RouteOpenedFact) calls.get(0);
        assertThat(fact.fromSize()).isEqualTo(MarketSize.DEFAULT);
        assertThat(fact.toSize()).isEqualTo(new MarketSize(5));
    }

    @Test
    void routeOpenedFromBeforeHubsHasNoHub() throws Exception {
        routes.onRouteEvent(record(envelope("network.RouteOpened", 1, """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","distanceKm":5479,"hubId":null}"""
                .formatted(route, player))));
        assertThat(((RouteOpenedFact) calls.get(0)).hubId()).isNull();
    }

    @Test
    void routeClosedAndOtherRouteEvents() throws Exception {
        routes.onRouteEvent(record(envelope("network.RouteClosed", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(route, player))));
        routes.onRouteEvent(record(envelope("network.RouteRequested", 1, "{}")));
        assertThat(calls).containsExactly(new RouteClosedFact(eventId, OCCURRED, RouteId.of(route), PlayerId.of(player)));
    }

    @Test
    void badRouteEventsAreNotRetried() {
        assertThatThrownBy(() -> routes.onRouteEvent(record(envelope("network.RouteOpened", 2, routeOpened("")))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> routes.onRouteEvent(record(envelope("network.RouteOpened", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\",\"from\":\"DXB\",\"to\":\"LHR\"}".formatted(route, player)))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    // --- fleet.aircraft.events.v1 ------------------------------------------------------------------

    String assigned(String extra) {
        return """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":2,"departures":[8640,600]%s}"""
                .formatted(plane, player, route, extra);
    }

    @Test
    void aircraftAssignedWithTheRound7Fields() throws Exception {
        aircraft.onAircraftEvent(record(envelope("fleet.AircraftAssigned", 1, assigned(
                ",\"economy\":150,\"business\":20,\"first\":8,\"cruiseKmh\":850,\"roundTripMinutes\":780,\"distanceKm\":5479"))));

        AircraftAssignedFact fact = (AircraftAssignedFact) calls.get(0);
        assertThat(fact.supply()).isNotNull();
        assertThat(fact.supply().seats()).isEqualTo(new Seats(150, 20, 8));
        assertThat(fact.supply().cabinUnits()).isEqualTo(150 + 40 + 24);
        assertThat(fact.supply().cruiseKmh()).isEqualTo(850);
        assertThat(fact.supply().distanceKm()).isEqualTo(5479);
        assertThat(fact.supply().departures().minutes()).containsExactly(600, 8640);
    }

    @Test
    void aircraftAssignedFromRound6HasNoSupply() throws Exception {
        aircraft.onAircraftEvent(record(envelope("fleet.AircraftAssigned", 1, assigned(""))));

        AircraftAssignedFact fact = (AircraftAssignedFact) calls.get(0);
        assertThat(fact.supply()).isNull();
        assertThat(fact.routeId()).isEqualTo(RouteId.of(route));
    }

    @Test
    void aircraftAssignedWithoutDeparturesHasNoSupply() throws Exception {
        aircraft.onAircraftEvent(record(envelope("fleet.AircraftAssigned", 1, """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":2,"economy":150,"business":0,
                 "first":0,"cruiseKmh":850,"distanceKm":5479}""".formatted(plane, player, route))));
        assertThat(((AircraftAssignedFact) calls.get(0)).supply()).isNull();
    }

    @Test
    void aircraftUnassignedAndOtherAircraftEvents() throws Exception {
        aircraft.onAircraftEvent(record(envelope("fleet.AircraftUnassigned", 1,
                "{\"aircraftId\":\"%s\",\"playerId\":\"%s\",\"routeId\":\"%s\",\"reason\":\"PLAYER\"}"
                        .formatted(plane, player, route))));
        aircraft.onAircraftEvent(record(envelope("fleet.AircraftSold", 1, "{}")));
        assertThat(calls).singleElement().isInstanceOf(AircraftUnassignedFact.class);
    }

    // --- world.world.events.v1 ---------------------------------------------------------------------

    @Test
    void gameWorldStarted() throws Exception {
        world.onWorldEvent(record(envelope("world.GameWorldStarted", 1,
                "{\"worldId\":\"w\",\"gameEpoch\":\"2030-01-01T00:00:00Z\",\"startedAt\":\"2026-12-11T04:14:50Z\",\"speed\":60}")));
        assertThat(calls).containsExactly(new GameWorldStartedFact(eventId, OCCURRED,
                Instant.parse("2030-01-01T00:00:00Z"), Instant.parse("2026-12-11T04:14:50Z"), 60));
        assertThatThrownBy(() -> world.onWorldEvent(record(envelope("world.GameWorldStarted", 1,
                "{\"gameEpoch\":\"x\",\"startedAt\":\"2026-12-11T04:14:50Z\",\"speed\":60}"))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    // --- wallet.wallet.events.v1 -------------------------------------------------------------------

    @Test
    void walletAnswers() throws Exception {
        wallet.onWalletEvent(record(envelope("wallet.WalletCredited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\",\"currency\":\"CASH\",\"amount\":5,\"balances\":{}}"
                        .formatted(player, request))));
        wallet.onWalletEvent(record(envelope("wallet.WalletDebitRejected", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\",\"rejectionCode\":\"wallet.insufficient_funds\"}"
                        .formatted(player, request))));
        wallet.onWalletEvent(record(envelope("wallet.WalletCreated", 1, "{}")));

        assertThat(calls).containsExactly(
                new WalletAnswerCommand(eventId, WalletAnswerCommand.Kind.CREDITED, RequestId.of(request),
                        PlayerId.of(player), null),
                new WalletAnswerCommand(eventId, WalletAnswerCommand.Kind.DEBIT_REJECTED, RequestId.of(request),
                        PlayerId.of(player), "wallet.insufficient_funds"));
        assertThatThrownBy(() -> wallet.onWalletEvent(record(envelope("wallet.WalletDebitRejected", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\"}".formatted(player, request)))))
                .isInstanceOf(UnprocessableEventException.class);
    }
}
