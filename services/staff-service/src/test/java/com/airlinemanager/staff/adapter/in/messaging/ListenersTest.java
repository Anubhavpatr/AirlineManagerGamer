package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.staff.application.port.in.GameWorldStartedFact;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.application.port.in.WalletAnswerCommand;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The upstream events as staff reads them (round 10 brief, A): optional fields absent or null are tolerated. */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> opened = new ArrayList<>();
    final List<Object> removed = new ArrayList<>();
    final List<Object> answers = new ArrayList<>();
    final List<Object> clocks = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    final String asset = UUID.randomUUID().toString();

    final RecordAssetUseCase record = new RecordAssetUseCase() {
        @Override
        public Outcome assetOpened(AssetFact fact) {
            opened.add(fact);
            return Outcome.APPLIED;
        }

        @Override
        public Outcome assetRemoved(AssetFact fact) {
            removed.add(fact);
            return Outcome.APPLIED;
        }
    };
    final HubEventsListener hubs = new HubEventsListener(record, reader);
    final RouteEventsListener routes = new RouteEventsListener(record, reader);
    final AircraftEventsListener aircraft = new AircraftEventsListener(record, reader);
    final WalletEventsListener wallet = new WalletEventsListener(c -> {
        answers.add(c);
        return HandleWalletAnswerUseCase.Outcome.of(HandleWalletAnswerUseCase.Outcome.Kind.UNKNOWN_REQUEST);
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        clocks.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"test","payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> rec(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    AssetFact fact(AssetKind kind, int jobs) {
        return new AssetFact(eventId, PlayerId.of(player), kind, asset, jobs);
    }

    @Test
    void aHubBrings25Jobs() throws Exception {
        hubs.onHubEvent(rec(envelope("network.HubOpened", 1, """
                {"hubId":"%s","playerId":"%s","iata":"DXB","latitude":25.2,"longitude":55.3,"runwayCategory":4,
                 "free":true,"price":0}""".formatted(asset, player))));
        assertThat(opened).containsExactly(fact(AssetKind.HUB, 25));
    }

    @Test
    void routesBringJobsByDistanceAndCloseByRouteId() throws Exception {
        routes.onRouteEvent(rec(envelope("network.RouteOpened", 1, """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","distanceKm":5500,"hubId":"h",
                 "fromMarketSize":null}""".formatted(asset, player))));
        routes.onRouteEvent(rec(envelope("network.RouteClosed", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(asset, player))));
        assertThat(opened).containsExactly(fact(AssetKind.ROUTE, 9)); // 6 + floor(5500 / 1500)
        assertThat(removed).containsExactly(fact(AssetKind.ROUTE, 0));
    }

    @Test
    void aRouteWithoutDistanceIsUnprocessable() {
        assertThatThrownBy(() -> routes.onRouteEvent(rec(envelope("network.RouteOpened", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(asset, player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> routes.onRouteEvent(rec(envelope("network.RouteOpened", 1,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\",\"distanceKm\":-1}".formatted(asset, player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(opened).isEmpty();
    }

    @Test
    void aircraftBringJobsByCabinUnitsAndAMissingClassCountsZero() throws Exception {
        aircraft.onAircraftEvent(rec(envelope("fleet.AircraftDelivered", 1, """
                {"aircraftId":"%s","playerId":"%s","modelId":"A320","economy":150,"business":12,"first":null}"""
                .formatted(asset, player))));
        aircraft.onAircraftEvent(rec(envelope("fleet.AircraftSold", 1, """
                {"aircraftId":"%s","playerId":"%s","value":1000}""".formatted(asset, player))));
        assertThat(opened).containsExactly(fact(AssetKind.AIRCRAFT, 9)); // 3 + ceil(174 / 30)
        assertThat(removed).containsExactly(fact(AssetKind.AIRCRAFT, 0));
    }

    @Test
    void otherEventsAndOtherVersionsAreHandledByTheReader() throws Exception {
        aircraft.onAircraftEvent(rec(envelope("fleet.AircraftAssigned", 1, "{}")));
        routes.onRouteEvent(rec(envelope("network.FaresChanged", 1, "{}")));
        assertThat(opened).isEmpty();
        assertThatThrownBy(() -> hubs.onHubEvent(rec(envelope("network.HubOpened", 2,
                "{\"hubId\":\"%s\",\"playerId\":\"%s\"}".formatted(asset, player)))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void walletAnswersCarryTheRequestAndPlayer() throws Exception {
        String request = UUID.randomUUID().toString();
        String payload = """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":3000,"reason":"staff.hiring",
                 "balances":{"CASH":1}}""".formatted(player, request);
        wallet.onWalletEvent(rec(envelope("wallet.WalletDebited", 1, payload)));
        wallet.onWalletEvent(rec(envelope("wallet.WalletDebitRejected", 1, payload)));
        wallet.onWalletEvent(rec(envelope("wallet.WalletCredited", 1, payload)));
        wallet.onWalletEvent(rec(envelope("wallet.WalletOpened", 1, "{}")));
        assertThat(answers).extracting(a -> ((WalletAnswerCommand) a).kind())
                .containsExactly(WalletAnswer.DEBITED, WalletAnswer.DEBIT_REJECTED, WalletAnswer.CREDITED);
        assertThat(answers).allSatisfy(a -> {
            assertThat(((WalletAnswerCommand) a).requestId()).isEqualTo(UUID.fromString(request));
            assertThat(((WalletAnswerCommand) a).playerId()).isEqualTo(PlayerId.of(player));
        });
    }

    @Test
    void theGameClockIsCached() throws Exception {
        world.onWorldEvent(rec(envelope("world.GameWorldStarted", 1, """
                {"gameEpoch":"2031-01-06T00:00:00Z","startedAt":"2026-12-14T04:00:00Z","speed":1}""")));
        assertThat(clocks).singleElement().isInstanceOf(GameWorldStartedFact.class);
    }
}
