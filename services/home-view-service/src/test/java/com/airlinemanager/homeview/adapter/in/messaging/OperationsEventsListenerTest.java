package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.application.port.in.DailyResultSettledFact;
import com.airlinemanager.homeview.application.port.in.DailyResultUnpaidFact;
import com.airlinemanager.homeview.application.port.in.ProjectOperationsUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.fasterxml.jackson.core.JsonProcessingException;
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

/**
 * Parsing of {@code operations.result.events.v1} (ADR 0023), without Kafka or Spring. Payload
 * fixtures follow the frozen event table of the round 7 brief (section B, "Events").
 */
class OperationsEventsListenerTest {

    final List<DailyResultSettledFact> settled = new ArrayList<>();
    final List<DailyResultUnpaidFact> unpaid = new ArrayList<>();
    final OperationsEventsListener listener = new OperationsEventsListener(new ProjectOperationsUseCase() {
        @Override
        public ProjectionOutcome dailyResultSettled(DailyResultSettledFact fact) {
            settled.add(fact);
            return ProjectionOutcome.APPLIED;
        }

        @Override
        public ProjectionOutcome dailyResultUnpaid(DailyResultUnpaidFact fact) {
            unpaid.add(fact);
            return ProjectionOutcome.APPLIED;
        }
    }, new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String playerId = UUID.randomUUID().toString();

    String event(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"DailyResult","aggregateId":"%s",
                 "occurredAt":"2026-12-12T04:14:51Z","producer":"operations-service","payload":%s}
                """.formatted(eventId, type, version, playerId, payload);
    }

    /** {@code operations.DailyResultSettled} v1: playerId, gameDay, revenue, costs, profit, passengers, routes. */
    String settledPayload(String gameDay) {
        return """
                {"playerId":"%s","gameDay":"%s","revenue":120500,"costs":98250,"profit":22250,
                 "passengers":1312,"routes":2,"futureField":true}""".formatted(playerId, gameDay);
    }

    /** {@code operations.DailyResultUnpaid} v1: playerId, gameDay, amount, reason. */
    String unpaidPayload(String amount) {
        return """
                {"playerId":"%s","gameDay":"2066-09-12","amount":%s,"reason":"wallet.insufficient_funds"}"""
                .formatted(playerId, amount);
    }

    void receive(String value) throws JsonProcessingException {
        listener.onResultEvent(new ConsumerRecord<>(OperationsEvents.RESULT_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void dailyResultSettledBecomesTheHomeResult() throws Exception {
        receive(event("operations.DailyResultSettled", 1, settledPayload("2066-09-11")));

        assertThat(settled).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.occurredAt()).isEqualTo(Instant.parse("2026-12-12T04:14:51Z"));
            assertThat(f.playerId().toString()).isEqualTo(playerId);
            assertThat(f.gameDay()).isEqualTo(LocalDate.parse("2066-09-11"));
            assertThat(f.revenue()).isEqualTo(120_500);
            assertThat(f.costs()).isEqualTo(98_250);
            assertThat(f.profit()).isEqualTo(22_250);
        });
    }

    @Test
    void dailyResultUnpaidCarriesTheAmount() throws Exception {
        receive(event("operations.DailyResultUnpaid", 1, unpaidPayload("4100")));

        assertThat(unpaid).singleElement().satisfies(f -> {
            assertThat(f.gameDay()).isEqualTo(LocalDate.parse("2066-09-12"));
            assertThat(f.amount()).isEqualTo(4_100);
        });
    }

    @Test
    void otherOperationsEventsAreIgnored() throws Exception {
        receive(event("operations.FaresChanged", 1, "{}"));
        receive(event("operations.SomethingNew", 3, "{}"));

        assertThat(settled).isEmpty();
        assertThat(unpaid).isEmpty();
    }

    @Test
    void badShapesAreUnprocessable() {
        assertThatThrownBy(() -> receive(event("operations.DailyResultSettled", 2, settledPayload("2066-09-11"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(event("operations.DailyResultSettled", 1, settledPayload("12/09/2066"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(event("operations.DailyResultSettled", 1,
                "{\"playerId\":\"" + playerId + "\",\"gameDay\":\"2066-09-11\",\"revenue\":1}")))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(event("operations.DailyResultUnpaid", 1, unpaidPayload("-1"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(event("operations.DailyResultUnpaid", 1, unpaidPayload("null"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(event("operations.DailyResultUnpaid", 1,
                "{\"playerId\":\"nope\",\"gameDay\":\"2066-09-12\",\"amount\":1}")))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(settled).isEmpty();
        assertThat(unpaid).isEmpty();
    }
}
