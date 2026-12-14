package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.progression.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.GameWorldStartedFact;
import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;
import com.airlinemanager.progression.application.port.in.ResearchGrantFact;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The four consumed topics as progression reads them; every round 9 field optional. */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    static final Instant OCCURRED = Instant.parse("2026-12-11T04:14:51Z");

    final ResultEventsListener results = new ResultEventsListener(f -> {
        calls.add(f);
        return RecordDailyResultUseCase.Outcome.RECORDED;
    }, reader);
    final PlayerEventsListener players = new PlayerEventsListener(f -> {
        calls.add(f);
        return ReplicatePlayerNameUseCase.Outcome.APPLIED;
    }, reader);
    final ResearchEventsListener research = new ResearchEventsListener(f -> {
        calls.add(f);
        return GrantCharacteristicPointsUseCase.Outcome.GRANTED;
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        calls.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);

    String envelope(String type, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"test","payload":%s}
                """.formatted(eventId, type, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    DailyResultFact fact(Long structural, Long profit, Long amount) {
        return new DailyResultFact(eventId, OCCURRED, PlayerId.of(player), LocalDate.parse("2026-12-14"), structural,
                profit, amount);
    }

    @Test
    void settledDaysOfRounds7And9() throws Exception {
        results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"%s","gameDay":"2026-12-14","revenue":26000,"costs":9200,"profit":16800,
                 "passengers":200,"routes":1}""".formatted(player))));
        results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"%s","gameDay":"2026-12-14","revenue":26000,"costs":9200,"profit":16800,
                 "passengers":200,"routes":1,"loanCharges":1815,"structuralProfit":14985}""".formatted(player))));
        results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"%s","gameDay":"2026-12-14","profit":16800,"structuralProfit":null}""".formatted(player))));
        assertThat(calls).containsExactly(fact(null, 16_800L, null), fact(14_985L, 16_800L, null),
                fact(null, 16_800L, null));
    }

    @Test
    void unpaidDaysOfRounds7And9() throws Exception {
        results.onResultEvent(record(envelope("operations.DailyResultUnpaid", """
                {"playerId":"%s","gameDay":"2026-12-14","amount":4200,"reason":"wallet.insufficient_funds"}"""
                .formatted(player))));
        results.onResultEvent(record(envelope("operations.DailyResultUnpaid", """
                {"playerId":"%s","gameDay":"2026-12-14","amount":4200,"reason":"wallet.insufficient_funds",
                 "profit":-4200,"revenue":1000,"costs":5200,"loanCharges":1815,"structuralProfit":-6015}"""
                .formatted(player))));
        assertThat(calls).containsExactly(fact(null, null, 4_200L), fact(-6_015L, -4_200L, 4_200L));
    }

    @Test
    void aResultWithoutAnyAmountOrWithABadDayIsUnprocessable() {
        assertThatThrownBy(() -> results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"%s","gameDay":"2026-12-14"}""".formatted(player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"%s","gameDay":"14.12.2026","profit":1}""".formatted(player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> results.onResultEvent(record(envelope("operations.DailyResultSettled", """
                {"playerId":"nope","gameDay":"2026-12-14","profit":1}"""))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> results.onResultEvent(record(envelope("operations.DailyResultSettled",
                "{\"gameDay\":\"2026-12-14\",\"profit\":1}")))).isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void otherOperationsEventsAreIgnored() throws Exception {
        results.onResultEvent(record(envelope("operations.DailyResultComputed", "{\"x\":1}")));
        assertThat(calls).isEmpty();
    }

    @Test
    void displayNamesFromBothPlayerEvents() throws Exception {
        players.onPlayerEvent(record(envelope("player.PlayerCreated", """
                {"playerId":"%s","displayName":"Sky Air","avatarUrl":null,"rank":1}""".formatted(player))));
        players.onPlayerEvent(record(envelope("player.PlayerProfileUpdated", """
                {"playerId":"%s","displayName":" Sky Air 2 "}""".formatted(player))));
        assertThat(calls).containsExactly(new PlayerNameFact(eventId, OCCURRED, PlayerId.of(player), "Sky Air"),
                new PlayerNameFact(eventId, OCCURRED, PlayerId.of(player), "Sky Air 2"));
        assertThatThrownBy(() -> players.onPlayerEvent(record(envelope("player.PlayerCreated", """
                {"playerId":"%s","displayName":"  "}""".formatted(player))))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> players.onPlayerEvent(record(envelope("player.PlayerCreated", """
                {"playerId":"%s"}""".formatted(player))))).isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void researchPointsAreTheSumOfTheCharacteristicPointsEffects() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchCompleted", """
                {"playerId":"%s","researchId":"GEN-BONUS-2","track":"GENERAL","level":2,
                 "completedAt":"2026-12-11T04:14:51Z","effects":[{"kind":"CHARACTERISTIC_POINTS","ref":null,"value":100},
                 {"kind":"BANK_UNLOCK","ref":"MINIBANK","value":null},{"kind":"FUTURE_KIND","value":7}]}"""
                .formatted(player))));
        assertThat(calls).containsExactly(new ResearchGrantFact(eventId, PlayerId.of(player), "GEN-BONUS-2", 100));
    }

    @Test
    void researchWithoutCharacteristicPointsIsIgnored() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchCompleted", """
                {"playerId":"%s","researchId":"GEN-LAB-1","effects":[{"kind":"LAB_LEVEL","value":1}]}"""
                .formatted(player))));
        research.onResearchEvent(record(envelope("research.ResearchCompleted", """
                {"playerId":"%s","researchId":"AIR-AL-140"}""".formatted(player))));
        research.onResearchEvent(record(envelope("research.ResearchCompleted", """
                {"playerId":"%s","researchId":"X","effects":[null,{"kind":"CHARACTERISTIC_POINTS","value":null}]}"""
                .formatted(player))));
        research.onResearchEvent(record(envelope("research.ResearchStarted", "{\"playerId\":\"x\"}")));
        assertThat(calls).isEmpty();
    }

    @Test
    void gameWorldStarted() throws Exception {
        world.onWorldEvent(record(envelope("world.GameWorldStarted", """
                {"worldId":"w","gameEpoch":"2026-12-14T00:00:00Z","startedAt":"2026-12-11T04:00:00Z","speed":4}""")));
        assertThat(calls).singleElement().isEqualTo(new GameWorldStartedFact(eventId, OCCURRED,
                Instant.parse("2026-12-14T00:00:00Z"), Instant.parse("2026-12-11T04:00:00Z"), 4));
    }
}
