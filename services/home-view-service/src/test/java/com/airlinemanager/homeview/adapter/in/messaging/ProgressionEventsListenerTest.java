package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectStandingUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RankRecordedFact;
import com.airlinemanager.homeview.application.port.in.StarsChangedFact;
import com.airlinemanager.homeview.domain.model.PlayerId;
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

/** Parsing of {@code progression.standing.events.v1} (ADR 0031), payloads as in the round 9 brief. */
class ProgressionEventsListenerTest {

    final List<Object> calls = new ArrayList<>();
    final ProgressionEventsListener listener = new ProgressionEventsListener(new ProjectStandingUseCase() {
        @Override
        public ProjectionOutcome starsChanged(StarsChangedFact fact) {
            calls.add(fact);
            return ProjectionOutcome.APPLIED;
        }

        @Override
        public ProjectionOutcome rankRecorded(RankRecordedFact fact) {
            calls.add(fact);
            return ProjectionOutcome.APPLIED;
        }
    }, new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    static final Instant AT = Instant.parse("2026-12-14T04:14:51Z");
    static final LocalDate DAY = LocalDate.parse("2066-09-11");

    ConsumerRecord<String, String> event(String type, String payload) {
        return new ConsumerRecord<>("progression.standing.events.v1", 0, 0L, player, """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Standing","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"progression-service","payload":%s}
                """.formatted(eventId, type, player, payload));
    }

    @Test
    void starsChangedWithPreviousStarsNullOrAValue() throws Exception {
        listener.onStandingEvent(event("progression.StarsChanged", """
                {"playerId":"%s","gameDay":"2066-09-11","stars":0,"previousStars":null,"tier":"NONE",
                 "sevenDayAverage":-15}""".formatted(player)));
        listener.onStandingEvent(event("progression.StarsChanged", """
                {"playerId":"%s","gameDay":"2066-09-11","stars":2,"previousStars":1,"tier":"REGIONAL",
                 "sevenDayAverage":20000}""".formatted(player)));
        assertThat(calls).containsExactly(
                new StarsChangedFact(eventId, AT, PlayerId.of(player), DAY, 0, "NONE", -15),
                new StarsChangedFact(eventId, AT, PlayerId.of(player), DAY, 2, "REGIONAL", 20_000));
    }

    @Test
    void rankRecordedWithPreviousPositionNullOrAValue() throws Exception {
        listener.onStandingEvent(event("progression.RankRecorded", """
                {"playerId":"%s","gameDay":"2066-09-11","position":3,"previousPosition":null,"players":12,
                 "sevenDayAverage":5000,"stars":1,"tier":"REGIONAL"}""".formatted(player)));
        listener.onStandingEvent(event("progression.RankRecorded", """
                {"playerId":"%s","gameDay":"2066-09-11","position":2,"previousPosition":3,"players":12,
                 "sevenDayAverage":5000,"stars":1,"tier":"REGIONAL"}""".formatted(player)));
        assertThat(calls).containsExactly(
                new RankRecordedFact(eventId, AT, PlayerId.of(player), DAY, 3, 12, 5_000, 1, "REGIONAL"),
                new RankRecordedFact(eventId, AT, PlayerId.of(player), DAY, 2, 12, 5_000, 1, "REGIONAL"));
    }

    @Test
    void allocationsAreIgnoredAndBadPayloadsGoToTheDlt() throws Exception {
        listener.onStandingEvent(event("progression.CharacteristicPointsAllocated", """
                {"playerId":"%s","characteristic":"COMFORT","points":10,"total":10,"unallocated":0}"""
                .formatted(player)));
        assertThat(calls).isEmpty();
        assertThatThrownBy(() -> listener.onStandingEvent(event("progression.RankRecorded", """
                {"playerId":"%s","gameDay":"2066-09-11","position":13,"players":12,"sevenDayAverage":1,"stars":0,
                 "tier":"NONE"}""".formatted(player)))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onStandingEvent(event("progression.StarsChanged", """
                {"playerId":"%s","gameDay":"2066-09-11","tier":"NONE","sevenDayAverage":1}""".formatted(player))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onStandingEvent(event("progression.StarsChanged", """
                {"playerId":"x","gameDay":"2066-09-11","stars":0,"tier":"NONE","sevenDayAverage":1}""")))
                .isInstanceOf(UnprocessableEventException.class);
    }
}
