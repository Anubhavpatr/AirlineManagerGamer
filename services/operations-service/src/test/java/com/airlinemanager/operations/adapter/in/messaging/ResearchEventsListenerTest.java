package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.in.ServiceUnlockFact;
import com.airlinemanager.operations.application.port.in.StudyDiscountFact;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;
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
 * Consumer contract test of {@code research.ResearchCompleted} v1 (brief section A, round 7 contract lesson):
 * research-service's exact JSON (its {@code OutboxDomainEventPublisherTest}), plus several effects, an unknown
 * kind, no effects, absent effects, a {@code null} entry and odd values.
 */
class ResearchEventsListenerTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final List<StudyDiscountFact> calls = new ArrayList<>();
    final List<ServiceUnlockFact> unlockCalls = new ArrayList<>();
    final ResearchEventsListener listener = new ResearchEventsListener(f -> {
        calls.add(f);
        return ApplyStudyDiscountsUseCase.Outcome.APPLIED;
    }, f -> {
        unlockCalls.add(f);
        return ReplicateServiceUnlocksUseCase.Outcome.APPLIED;
    }, new EnvelopeReader(mapper));
    final UUID eventId = UUID.randomUUID();

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"PlayerResearch",
                 "aggregateId":"%s","occurredAt":"2026-12-14T09:00:00Z","producer":"research-service","payload":%s}
                """.formatted(eventId, type, version, PLAYER, payload);
    }

    void deliver(String payload) throws Exception {
        listener.onResearchEvent(new ConsumerRecord<>("research.research.events.v1", 0, 0L, PLAYER,
                envelope("research.ResearchCompleted", 1, payload)));
    }

    @Test
    void theProducersAuditDiscountJson() throws Exception {
        deliver("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"GEN-TEAM-2","track":"GENERAL",\
                "level":2,"completedAt":"2026-12-14T10:00:00Z",\
                "effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":20}]}""");
        assertThat(calls).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.playerId().toString()).isEqualTo(PLAYER);
            assertThat(f.completedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
            assertThat(f.auditPercent()).isEqualTo(20L);
            assertThat(f.simulationPercent()).isNull();
        });
    }

    @Test
    void severalEffectsWithAnUnknownKindANullEntryAndOddValues() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"GEN-X","track":"GENERAL","level":3,"completedAt":"2026-12-14T10:00:00Z",
                 "effects":[{"kind":"SIMULATION_DISCOUNT_PERCENT","ref":null,"value":45},
                            null,
                            {"kind":"COFFEE_DISCOUNT_PERCENT","ref":"X","value":99},
                            {"kind":"AUDIT_DISCOUNT_PERCENT","value":"thirty"},
                            {"kind":"AUDIT_DISCOUNT_PERCENT","value":null},
                            {"kind":"AUDIT_DISCOUNT_PERCENT"},
                            {"kind":"AUDIT_DISCOUNT_PERCENT","value":30},
                            {"kind":"LAB_LEVEL","value":3},
                            {"kind":"BANK_UNLOCK","ref":"SUMMIT","value":null}],
                 "futureField":{"a":1}}""".formatted(PLAYER));
        assertThat(calls).singleElement().satisfies(f -> {
            assertThat(f.auditPercent()).isEqualTo(30L);
            assertThat(f.simulationPercent()).isEqualTo(45L);
        });
    }

    @Test
    void noDiscountWritesNothing() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"AIR-MR-170","track":"AIRCRAFT","level":1,"completedAt":"2026-12-14T10:00:00Z",
                 "effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"MR-170","value":null}]}""".formatted(PLAYER));
        deliver("""
                {"playerId":"%s","researchId":"GEN-CARGO-1","effects":[]}""".formatted(PLAYER));
        deliver("""
                {"playerId":"%s","researchId":"GEN-CARGO-1"}""".formatted(PLAYER));
        deliver("""
                {"playerId":"%s","researchId":"GEN-CARGO-1","effects":null}""".formatted(PLAYER));
        deliver("{}");
        assertThat(calls).isEmpty();
    }

    @Test
    void aMissingOrMalformedCompletedAtFallsBackToTheEnvelope() throws Exception {
        deliver("""
                {"playerId":"%s","effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","value":10}]}""".formatted(PLAYER));
        deliver("""
                {"playerId":"%s","completedAt":"soon","effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","value":10}]}"""
                .formatted(PLAYER));
        assertThat(calls).extracting(StudyDiscountFact::completedAt)
                .containsOnly(Instant.parse("2026-12-14T09:00:00Z"));
    }

    @Test
    void researchStartedIsIgnoredAndADiscountWithoutPlayerGoesToTheDlt() throws Exception {
        listener.onResearchEvent(new ConsumerRecord<>("t", 0, 0L, PLAYER, envelope("research.ResearchStarted", 1, """
                {"playerId":"%s","researchId":"GEN-LAB-1","startedAt":"2026-12-14T10:00:00Z",\
                "completesAt":"2026-12-14T10:05:00Z"}""".formatted(PLAYER))));
        assertThat(calls).isEmpty();
        assertThatThrownBy(() -> deliver("""
                {"effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","value":10}]}"""))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onResearchEvent(new ConsumerRecord<>("t", 0, 0L, PLAYER,
                envelope("research.ResearchCompleted", 2, "{}")))).isInstanceOf(UnprocessableEventException.class);
    }

    // --- round 11: SERVICE_UNLOCK (brief S-c) ----------------------------------------------------------

    @Test
    void theProducersServiceUnlockJson() throws Exception {
        deliver("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"SRV-LOUNGES-PREMIUM","track":"SERVICES",\
                "level":1,"completedAt":"2026-12-14T10:00:00.123456Z",\
                "effects":[{"kind":"SERVICE_UNLOCK","ref":"LOUNGES:PREMIUM","value":null}]}""");
        assertThat(calls).as("no study discount").isEmpty();
        assertThat(unlockCalls).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.playerId().toString()).isEqualTo(PLAYER);
            assertThat(f.unlocks()).singleElement().satisfies(u -> {
                assertThat(u.serviceId()).isEqualTo(ServiceId.LOUNGES);
                assertThat(u.side()).isEqualTo(ServiceSide.PREMIUM);
                assertThat(u.researchId()).isEqualTo("SRV-LOUNGES-PREMIUM");
                assertThat(u.completedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00.123456Z"));
            });
        });
    }

    @Test
    void unknownServicesSidesAndMalformedRefsAreIgnored() throws Exception {
        deliver("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"SRV-X","track":"SERVICES","level":1,\
                "effects":[{"kind":"SERVICE_UNLOCK","ref":"CARGO_HOLD:PREMIUM"},{"kind":"SERVICE_UNLOCK","ref":"DESKS:LUXURY"},\
                {"kind":"SERVICE_UNLOCK","ref":"DESKS"},{"kind":"SERVICE_UNLOCK","ref":null},{"kind":"SERVICE_UNLOCK"},\
                {"kind":"SERVICE_UNLOCK","ref":"DESKS:BUDGET"}]}""");
        assertThat(unlockCalls).singleElement().satisfies(f -> {
            assertThat(f.unlocks()).singleElement().satisfies(u -> {
                assertThat(u.serviceId()).isEqualTo(ServiceId.DESKS);
                assertThat(u.side()).isEqualTo(ServiceSide.BUDGET);
                assertThat(u.completedAt()).as("envelope occurredAt").isEqualTo(Instant.parse("2026-12-14T09:00:00Z"));
            });
        });
    }

    @Test
    void anEventWithOnlyUnknownUnlocksCallsNothing() throws Exception {
        deliver("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"SRV-X","track":"FUTURE_TRACK","level":1,\
                "effects":[{"kind":"SERVICE_UNLOCK","ref":"CARGO_HOLD:PREMIUM"},{"kind":"FUTURE_KIND","ref":"X"}]}""");
        assertThat(unlockCalls).isEmpty();
        assertThat(calls).isEmpty();
    }
}
