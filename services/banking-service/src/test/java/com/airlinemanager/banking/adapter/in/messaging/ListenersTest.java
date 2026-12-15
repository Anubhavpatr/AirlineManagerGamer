package com.airlinemanager.banking.adapter.in.messaging;

import com.airlinemanager.banking.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.banking.application.port.in.GameWorldStartedFact;
import com.airlinemanager.banking.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact;
import com.airlinemanager.banking.application.port.in.WalletAnswerCommand;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.banking.domain.model.WalletAnswer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The three listeners without Kafka or Spring. The {@code ResearchCompleted} cases are the consumer
 * contract test of brief section A: the exact payload shape, several effects, unknown kinds, no effects,
 * missing optional fields and nulls.
 */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();

    final ResearchEventsListener research = new ResearchEventsListener(f -> {
        calls.add(f);
        return new ReplicateUnlockedBanksUseCase.Outcome(false, 0, 0);
    }, reader);
    final WalletEventsListener wallet = new WalletEventsListener(c -> {
        calls.add(c);
        return HandleWalletAnswerUseCase.Outcome.of(HandleWalletAnswerUseCase.Outcome.Kind.UNKNOWN_REQUEST);
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        calls.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);

    // Round 12 part 2: record, then judge (two mini transactions)
    final OperationsEventsListener operations = new OperationsEventsListener(f -> {
        calls.add(f);
        return com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase.Outcome.RECORDED;
    }, (playerId, day) -> {
        calls.add("judge " + playerId + " " + day);
        return 0;
    }, reader);

    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"test","futureField":1,"payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    ResearchCompletedFact onlyFact() {
        assertThat(calls).hasSize(1);
        return (ResearchCompletedFact) calls.get(0);
    }

    // --- research.research.events.v1 (contract, brief section A) --------------------------------------

    @Test
    void researchCompletedWithSeveralEffectsInTheFrozenShape() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchCompleted", 1, """
                {"playerId":"%s","researchId":"GEN-BANK-2","track":"GENERAL","level":2,
                 "completedAt":"2026-12-11T04:14:50Z","effects":[
                   {"kind":"BANK_UNLOCK","ref":"NORTHLINE","value":null},
                   {"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":20},
                   {"kind":"SIMULATION_DISCOUNT_PERCENT","value":30},
                   {"kind":"LAB_LEVEL","value":2},
                   {"kind":"CHARACTERISTIC_POINTS","value":5}]}
                """.formatted(player))));
        ResearchCompletedFact fact = onlyFact();
        assertThat(fact.eventId()).isEqualTo(eventId);
        assertThat(fact.playerId()).isEqualTo(PlayerId.of(player));
        assertThat(fact.researchId()).isEqualTo("GEN-BANK-2");
        assertThat(fact.effects()).containsExactly(
                new ResearchCompletedFact.Effect("BANK_UNLOCK", "NORTHLINE", null),
                new ResearchCompletedFact.Effect("AUDIT_DISCOUNT_PERCENT", null, 20L),
                new ResearchCompletedFact.Effect("SIMULATION_DISCOUNT_PERCENT", null, 30L),
                new ResearchCompletedFact.Effect("LAB_LEVEL", null, 2L),
                new ResearchCompletedFact.Effect("CHARACTERISTIC_POINTS", null, 5L));
    }

    @Test
    void unknownKindsAndUnknownFieldsAreCarriedWithoutFailing() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchCompleted", 1, """
                {"playerId":"%s","researchId":"GEN-X","track":"SPACE","level":9,"newField":{"a":1},
                 "effects":[{"kind":"TELEPORT_UNLOCK","ref":"MARS","value":"lots","extra":true},null]}
                """.formatted(player))));
        assertThat(onlyFact().effects())
                .containsExactly(new ResearchCompletedFact.Effect("TELEPORT_UNLOCK", "MARS", null));
    }

    @Test
    void noEffectsMissingEffectsAndNullEffectsAreEmpty() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchCompleted", 1,
                "{\"playerId\":\"%s\",\"researchId\":\"GEN-1\",\"effects\":[]}".formatted(player))));
        research.onResearchEvent(record(envelope("research.ResearchCompleted", 1,
                "{\"playerId\":\"%s\"}".formatted(player))));
        research.onResearchEvent(record(envelope("research.ResearchCompleted", 1,
                "{\"playerId\":\"%s\",\"researchId\":null,\"track\":null,\"level\":null,\"completedAt\":null,\"effects\":null}"
                        .formatted(player))));
        assertThat(calls).hasSize(3).allSatisfy(c -> assertThat(((ResearchCompletedFact) c).effects()).isEmpty());
    }

    @Test
    void researchStartedIsIgnored() throws Exception {
        research.onResearchEvent(record(envelope("research.ResearchStarted", 1,
                "{\"playerId\":\"%s\",\"researchId\":\"GEN-1\"}".formatted(player))));
        assertThat(calls).isEmpty();
    }

    @Test
    void researchCompletedWithoutPlayerIsUnprocessable() {
        assertThatThrownBy(() -> research.onResearchEvent(record(envelope("research.ResearchCompleted", 1,
                "{\"researchId\":\"GEN-1\",\"effects\":[]}"))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    // --- wallet.wallet.events.v1 ---------------------------------------------------------------------------

    @Test
    void walletAnswersAreCorrelatedByRequestId() throws Exception {
        String requestId = UUID.randomUUID().toString();
        wallet.onWalletEvent(record(envelope("wallet.WalletDebitRejected", 1, """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":5,"rejectionCode":"wallet.insufficient_funds"}
                """.formatted(player, requestId))));
        wallet.onWalletEvent(record(envelope("wallet.WalletDebited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\"}".formatted(player, requestId))));
        wallet.onWalletEvent(record(envelope("wallet.WalletCredited", 1,
                "{\"playerId\":\"%s\",\"requestId\":\"%s\"}".formatted(player, requestId))));
        wallet.onWalletEvent(record(envelope("wallet.WalletOpened", 1, "{}")));
        assertThat(calls).extracting(c -> ((WalletAnswerCommand) c).kind())
                .containsExactly(WalletAnswer.DEBIT_REJECTED, WalletAnswer.DEBITED, WalletAnswer.CREDITED);
        assertThat(((WalletAnswerCommand) calls.get(0)).requestId()).isEqualTo(RequestId.of(requestId));
    }

    // --- world.world.events.v1 -------------------------------------------------------------------------------

    @Test
    void gameWorldStartedIsCached() throws Exception {
        world.onWorldEvent(record(envelope("world.GameWorldStarted", 1, """
                {"gameEpoch":"2031-01-01T00:00:00Z","startedAt":"2026-12-11T04:00:00Z","speed":60}
                """)));
        assertThat(calls).singleElement().isInstanceOf(GameWorldStartedFact.class);
    }

    @Test
    void dailyResultsAreRecordedThenJudged() throws Exception {
        String settled = """
                {"playerId":"%s","gameDay":"2031-01-09","revenue":10,"costs":5,"profit":5,"passengers":3,"routes":1,
                 "loanCharges":1,"structuralProfit":-2,"payroll":6,"later":true}
                """.formatted(player);
        operations.onResultEvent(record(envelope("operations.DailyResultSettled", 1, settled)));
        String unpaid = """
                {"playerId":"%s","gameDay":"2031-01-10","amount":7,"reason":"wallet.insufficient_funds",
                 "structuralProfit":-7}
                """.formatted(player);
        operations.onResultEvent(record(envelope("operations.DailyResultUnpaid", 1, unpaid)));
        assertThat(calls).hasSize(4);
        var first = (com.airlinemanager.banking.application.port.in.StructuralProfitFact) calls.get(0);
        assertThat(first.eventId()).isEqualTo(eventId);
        assertThat(first.playerId().toString()).isEqualTo(player);
        assertThat(first.gameDay()).isEqualTo(java.time.LocalDate.of(2031, 1, 9));
        assertThat(first.structuralProfit()).isEqualTo(-2L);
        assertThat(calls.get(1)).isEqualTo("judge " + player + " 2031-01-09");
        assertThat(calls.get(3)).isEqualTo("judge " + player + " 2031-01-10");
    }

    @Test
    void aResultWithoutStructuralProfitIsStillJudged() throws Exception {
        operations.onResultEvent(record(envelope("operations.DailyResultSettled", 1,
                "{\"playerId\":\"%s\",\"gameDay\":\"2031-01-09\"}".formatted(player))));
        var fact = (com.airlinemanager.banking.application.port.in.StructuralProfitFact) calls.get(0);
        assertThat(fact.structuralProfit()).isNull();
        assertThat(calls).hasSize(2);
    }

    @Test
    void aResultWithoutPlayerOrDayIsUnprocessableAndOtherOperationsEventsAreIgnored() throws Exception {
        assertThatThrownBy(() -> operations.onResultEvent(record(envelope("operations.DailyResultSettled", 1,
                "{\"gameDay\":\"2031-01-09\"}")))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> operations.onResultEvent(record(envelope("operations.DailyResultSettled", 1,
                "{\"playerId\":\"%s\",\"gameDay\":\"yesterday\"}".formatted(player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> operations.onResultEvent(record(envelope("operations.DailyResultSettled", 2,
                "{}")))).isInstanceOf(UnprocessableEventException.class);
        operations.onResultEvent(record(envelope("operations.FaresChanged", 1, "{}")));
        assertThat(calls).isEmpty();
    }
}
