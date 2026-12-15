package com.airlinemanager.cargo.adapter.in.messaging;

import com.airlinemanager.cargo.application.port.in.CargoUnlocksFact;
import com.airlinemanager.cargo.application.port.in.FreighterAssignedFact;
import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.contracttesting.RecordingPort;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The upstream events as cargo reads them (round 13 brief, C-a): what is ignored, defaulted and refused. */
class ListenersTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";
    static final String ROUTE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    static final String AIRCRAFT = "dddddddd-eeee-ffff-0000-111111111111";
    static final Instant AT = Instant.parse("2026-12-14T04:14:51Z");

    final EnvelopeReader reader = new EnvelopeReader(
            com.fasterxml.jackson.databind.json.JsonMapper.builder().findAndAddModules().build());
    final RecordingPort<ReplicateRoutesUseCase> routes = RecordingPort.of(ReplicateRoutesUseCase.class, null);
    final RecordingPort<ReplicateFreightersUseCase> freighters =
            RecordingPort.of(ReplicateFreightersUseCase.class, null);
    final RecordingPort<ReplicateUnlocksUseCase> unlocks = RecordingPort.of(ReplicateUnlocksUseCase.class, null);
    final RecordingPort<HandleWalletAnswerUseCase> wallet = RecordingPort.of(HandleWalletAnswerUseCase.class, null);

    static ConsumerRecord<String, String> event(String type, int version, String payload) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"a",
                 "occurredAt":"%s","producer":"test","payload":%s}""".formatted(UUID.randomUUID(), type, version, AT,
                payload));
    }

    void assigned(String cargo) throws Exception {
        new AircraftEventsListener(freighters.port(), reader).onAircraftEvent(event("fleet.AircraftAssigned", 1, """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","economy":0%s}"""
                .formatted(AIRCRAFT, PLAYER, ROUTE, cargo)));
    }

    void research(String completedAt, String effects) throws Exception {
        new ResearchEventsListener(unlocks.port(), reader).onResearchEvent(event("research.ResearchCompleted", 1, """
                {"playerId":"%s","researchId":"R-1","track":"SOMETHING_NEW","completedAt":%s,"effects":%s}"""
                .formatted(PLAYER, completedAt, effects)));
    }

    @Test
    void aRouteWithANullSizeGetsTheDefault() throws Exception {
        new RouteEventsListener(routes.port(), reader).onRouteEvent(event("network.RouteOpened", 1, """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","distanceKm":5492,"fromMarketSize":null,
                 "toMarketSize":10,"hubId":"h"}""".formatted(ROUTE, PLAYER)));
        assertThat(routes.only("routeOpened", RouteOpenedFact.class).terms())
                .isEqualTo(new CargoTerms(5_492, new MarketSize(5), new MarketSize(10)));
    }

    @Test
    void passengerAircraftAreIgnored() throws Exception {
        assigned("");
        assigned(",\"cargoTonnes\":0,\"departures\":[480]");
        assigned(",\"cargoTonnes\":null");
        assigned(",\"cargoTonnes\":20,\"departures\":[480,1920]"); // the one freighter
        FreighterAssignedFact fact = freighters.only("freighterAssigned", FreighterAssignedFact.class);
        assertThat(fact.cargoTonnes()).isEqualTo(20);
        assertThat(fact.roundTripMinutes()).isNull();
        assertThat(fact.occurredAt()).isEqualTo(AT);
    }

    @Test
    void aFreighterWithoutDeparturesIsNotProcessable() {
        assertThatThrownBy(() -> assigned(",\"cargoTonnes\":20")).isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void onlyCargoEffectsOfResearchCount() throws Exception {
        research("\"2026-12-14T04:00:00Z\"", "null");
        research("\"2026-12-14T04:00:00Z\"", "[{\"kind\":\"AIRCRAFT_UNLOCK\",\"ref\":\"KF-20\"}]");
        research("\"2026-12-14T04:00:00Z\"", "[{\"kind\":\"CARGO_SERVICE_UNLOCK\",\"ref\":\"NOPE:PREMIUM\"}]");
        research("null", """
                [null,{"kind":"HIRING_DISCOUNT_PERCENT","value":20},{"kind":"CARGO_UNLOCKED"},
                 {"kind":"CARGO_SERVICE_UNLOCK","ref":"RATE_DESK:BUDGET"},
                 {"kind":"CARGO_SERVICE_UNLOCK","ref":"RATE_DESK:PREMIUM"},
                 {"kind":"CARGO_SERVICE_UNLOCK","ref":"RATE_DESK"},{"kind":"CARGO_SERVICE_UNLOCK","ref":null},
                 {"kind":"CARGO_SERVICE_UNLOCK","ref":"RATE_DESK:GOLD"}]""");
        assertThat(unlocks.only("researchCompleted", CargoUnlocksFact.class).unlocks()).containsExactly(
                CargoUnlock.cargo(PlayerId.of(PLAYER), "R-1", AT),
                CargoUnlock.service(PlayerId.of(PLAYER), CargoServiceId.RATE_DESK, ServiceSide.BUDGET, "R-1", AT),
                CargoUnlock.service(PlayerId.of(PLAYER), CargoServiceId.RATE_DESK, ServiceSide.PREMIUM, "R-1", AT));
    }

    @Test
    void aWalletAnswerWithAMalformedRequestIdIsNotProcessable() {
        WalletEventsListener listener = new WalletEventsListener(wallet.port(), reader);
        assertThatThrownBy(() -> listener.onWalletEvent(event("wallet.WalletCredited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"nope\"}".formatted(PLAYER))))
                .isInstanceOf(UnprocessableEventException.class);
    }
}
