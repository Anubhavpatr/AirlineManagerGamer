package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.domain.model.PlayerId;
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

/** Round 10 (B1): {@code staff.workforce.events.v1} as operations reads it. */
class StaffEventsListenerTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final List<PayrollRateFact> calls = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    static final Instant OCCURRED = Instant.parse("2026-12-14T04:14:51Z");

    final StaffEventsListener listener = new StaffEventsListener(f -> {
        calls.add(f);
        return ReplicatePayrollRateUseCase.Outcome.INSERTED;
    }, new EnvelopeReader(mapper));

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Workforce","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"staff-service","payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>(ConsumedTopics.WORKFORCE_EVENTS, 0, 0L, "key", value);
    }

    @Test
    void workforceChangedCarriesTheDailyPayroll() throws Exception {
        listener.onWorkforceEvent(record(envelope("staff.WorkforceChanged", 1, """
                {"playerId":"%s","jobs":37,"agencyWorkers":27,"permanentWorkers":10,"idleWorkers":0,
                 "dailyPayroll":3840,"changedAt":"2026-12-14T04:14:50Z","futureField":true}""".formatted(player))));
        assertThat(calls).containsExactly(new PayrollRateFact(eventId, PlayerId.of(player), 3_840,
                Instant.parse("2026-12-14T04:14:50Z")));
    }

    @Test
    void anAbsentNullOrMalformedChangedAtIsTheEnvelopesTime() throws Exception {
        for (String changedAt : new String[]{"", ",\"changedAt\":null", ",\"changedAt\":\"yesterday\""}) {
            listener.onWorkforceEvent(record(envelope("staff.WorkforceChanged", 1,
                    "{\"playerId\":\"%s\",\"dailyPayroll\":0%s}".formatted(player, changedAt))));
        }
        assertThat(calls).extracting(PayrollRateFact::changedAt).containsOnly(OCCURRED).hasSize(3);
    }

    @Test
    void aMissingOrNegativePayrollIsUnprocessable() {
        assertThatThrownBy(() -> listener.onWorkforceEvent(record(envelope("staff.WorkforceChanged", 1,
                "{\"playerId\":\"%s\"}".formatted(player))))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onWorkforceEvent(record(envelope("staff.WorkforceChanged", 1,
                "{\"playerId\":\"%s\",\"dailyPayroll\":-1}".formatted(player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onWorkforceEvent(record(envelope("staff.WorkforceChanged", 1,
                "{\"dailyPayroll\":10}")))).isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }

    @Test
    void otherEventTypesAreIgnored() throws Exception {
        listener.onWorkforceEvent(record(envelope("staff.SomethingElse", 1, "{}")));
        assertThat(calls).isEmpty();
    }
}
