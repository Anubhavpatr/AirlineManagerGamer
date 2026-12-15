package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.ResearchPerksFact;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 13 (U-e): {@code research.research.events.v1} as staff reads it; two steps per event with a staff perk. */
class ResearchEventsListenerTest {

    final List<Object> calls = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    RecordResearchPerksUseCase.Outcome recorded = RecordResearchPerksUseCase.Outcome.APPLIED;

    final ResearchEventsListener listener = new ResearchEventsListener(f -> {
        calls.add(f);
        return recorded;
    }, p -> {
        calls.add(p);
        return ApplyResearchPerksUseCase.Outcome.PAYROLL_CHANGED;
    }, new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    void receive(String type, String payload) throws Exception {
        listener.onResearchEvent(new ConsumerRecord<>(ConsumedTopics.RESEARCH_EVENTS, 0, 0L, player, """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Research","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"research-service","payload":%s}
                """.formatted(eventId, type, player, payload)));
    }

    void completed(String effects) throws Exception {
        receive("research.ResearchCompleted", """
                {"playerId":"%s","researchId":"GEN-STAFF-3","completedAt":"2026-12-14T04:14:50Z"%s}"""
                .formatted(player, effects));
    }

    @Test
    void theThreeTotalsAreStoredThenApplied() throws Exception {
        completed("""
                ,"effects":[{"kind":"HIRING_DISCOUNT_PERCENT","value":20},{"kind":"TRAINING_DISCOUNT_PERCENT","value":25},
                 {"kind":"MANAGER_COVER_BONUS","value":10},{"kind":"SOMETHING_NEW","ref":"X"},null]""");
        assertThat(calls).containsExactly(new ResearchPerksFact(eventId, PlayerId.of(player),
                new ResearchPerks(20, 25, 10), Instant.parse("2026-12-14T04:14:50Z")), PlayerId.of(player));
    }

    @Test
    void aDuplicateStillRunsTheSecondStep() throws Exception {
        recorded = RecordResearchPerksUseCase.Outcome.DUPLICATE_EVENT;
        completed(",\"effects\":[{\"kind\":\"MANAGER_COVER_BONUS\",\"value\":10}]");
        assertThat(calls).hasSize(2);
    }

    @Test
    void eventsWithoutAStaffPerkAreIgnored() throws Exception {
        completed("");
        completed(",\"effects\":null");
        completed(",\"effects\":[{\"kind\":\"AIRCRAFT_UNLOCK\",\"ref\":\"KF-20\"}]");
        completed(",\"effects\":[{\"kind\":\"HIRING_DISCOUNT_PERCENT\",\"value\":null}]");
        completed(",\"effects\":[{\"kind\":\"HIRING_DISCOUNT_PERCENT\",\"value\":\"a lot\"}]");
        receive("research.SomethingElse", "{}");
        assertThat(calls).isEmpty();
    }

    @Test
    void aPerkWithoutAPlayerIsUnprocessable() {
        assertThatThrownBy(() -> receive("research.ResearchCompleted",
                "{\"effects\":[{\"kind\":\"HIRING_DISCOUNT_PERCENT\",\"value\":10}]}"))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }
}
