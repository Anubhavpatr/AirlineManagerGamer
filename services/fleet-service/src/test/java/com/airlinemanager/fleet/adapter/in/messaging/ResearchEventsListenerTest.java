package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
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
 * Consumer contract test of {@code research.ResearchCompleted} v1 (brief section A, round 7 contract lesson):
 * the payloads are research-service's exact JSON ({@code OutboxDomainEventPublisherTest} there), plus several
 * effects, an unknown kind, no effects, absent effects and a {@code null} entry.
 */
class ResearchEventsListenerTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final List<ResearchCompletedFact> calls = new ArrayList<>();
    final ResearchEventsListener listener = new ResearchEventsListener(f -> {
        calls.add(f);
        return new UnlockModelsUseCase.Outcome(false, f.unlockedModelRefs().size(), 0);
    }, new EnvelopeReader(mapper));
    final UUID eventId = UUID.randomUUID();

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"PlayerResearch",
                 "aggregateId":"%s","occurredAt":"2026-12-14T10:00:00Z","producer":"research-service","payload":%s}
                """.formatted(eventId, type, version, PLAYER, payload);
    }

    void deliver(String payload) throws Exception {
        listener.onResearchEvent(new ConsumerRecord<>("research.research.events.v1", 0, 0L, PLAYER,
                envelope("research.ResearchCompleted", 1, payload)));
    }

    @Test
    void theProducersAircraftUnlockJson() throws Exception {
        deliver("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"AIR-MR-170","track":"AIRCRAFT",\
                "level":1,"completedAt":"2026-12-14T10:00:00Z",\
                "effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"MR-170","value":null}]}""");
        assertThat(calls).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.playerId().toString()).isEqualTo(PLAYER);
            assertThat(f.researchId()).isEqualTo("AIR-MR-170");
            assertThat(f.unlockedModelRefs()).containsExactly("MR-170");
        });
    }

    @Test
    void severalEffectsWithAnUnknownKindAndANullEntry() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"AIR-X","track":"AIRCRAFT","level":2,"completedAt":"2026-12-14T10:00:00Z",
                 "effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"NS-260","value":null},
                            {"kind":"TELEPORTER_UNLOCK","ref":"T-1","value":{"nested":true}},
                            null,
                            {"kind":"AIRCRAFT_UNLOCK","ref":"MR-300"},
                            {"kind":"AIRCRAFT_UNLOCK","ref":null,"value":null},
                            {"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":20},
                            {"kind":null}],
                 "futureField":[1,2]}""".formatted(PLAYER));
        assertThat(calls).singleElement().satisfies(f ->
                assertThat(f.unlockedModelRefs()).containsExactly("NS-260", "MR-300"));
    }

    @Test
    void noAircraftUnlockWritesNothing() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"GEN-TEAM-2","track":"GENERAL","level":2,"completedAt":"2026-12-14T10:00:00Z",
                 "effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":20}]}""".formatted(PLAYER));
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
    void researchStartedAndOtherEventsAreIgnored() throws Exception {
        listener.onResearchEvent(new ConsumerRecord<>("research.research.events.v1", 0, 0L, PLAYER,
                envelope("research.ResearchStarted", 1, """
                        {"playerId":"%s","researchId":"GEN-LAB-1","startedAt":"2026-12-14T10:00:00Z",\
                        "completesAt":"2026-12-14T10:05:00Z"}""".formatted(PLAYER))));
        assertThat(calls).isEmpty();
    }

    @Test
    void anUnlockWithoutPlayerOrInANewVersionGoesToTheDlt() {
        assertThatThrownBy(() -> deliver("""
                {"researchId":"AIR-MR-170","effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"MR-170"}]}"""))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> listener.onResearchEvent(new ConsumerRecord<>("t", 0, 0L, PLAYER,
                envelope("research.ResearchCompleted", 2, "{}")))).isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }

    // --- PURCHASE_DISCOUNT_CAP_BP (round 11, ADR 0039) ------------------------------------------------

    @Test
    void theProducersPurchaseDiscountCapJson() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"GEN-FLEET-1","track":"GENERAL","level":2,\
                "completedAt":"2026-12-14T10:00:00.123456Z",\
                "effects":[{"kind":"PURCHASE_DISCOUNT_CAP_BP","ref":null,"value":800}]}""".formatted(PLAYER));
        assertThat(calls).singleElement().satisfies(f -> {
            assertThat(f.researchId()).isEqualTo("GEN-FLEET-1");
            assertThat(f.unlockedModelRefs()).isEmpty();
            assertThat(f.discountCapBp()).isEqualTo(800);
        });
    }

    @Test
    void theLargestValidCapOfAnEventCountsAndUnlocksStillPassThrough() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"X","track":"SERVICES","effects":[
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":1000},
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":1200},
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":"9999"},
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":99999},
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":1300.5},
                   {"kind":"PURCHASE_DISCOUNT_CAP_BP"},
                   {"kind":"SERVICE_UNLOCK","ref":"LOUNGES:PREMIUM"},
                   {"kind":"AIRCRAFT_UNLOCK","ref":"MR-170"}]}""".formatted(PLAYER));
        assertThat(calls).singleElement().satisfies(f -> {
            assertThat(f.discountCapBp()).isEqualTo(1200);
            assertThat(f.unlockedModelRefs()).containsExactly("MR-170");
        });
    }

    @Test
    void aCapWithoutAValidValueAndOtherNewKindsWriteNothing() throws Exception {
        deliver("""
                {"playerId":"%s","researchId":"X","effects":[{"kind":"PURCHASE_DISCOUNT_CAP_BP","value":null},
                 {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":0},{"kind":"PURCHASE_DISCOUNT_CAP_BP","value":-5},
                 {"kind":"PURCHASE_DISCOUNT_CAP_BP","value":{"bp":800}}]}""".formatted(PLAYER));
        deliver("""
                {"playerId":"%s","researchId":"SRV-LOUNGES-PREMIUM","track":"SERVICES","level":1,
                 "effects":[{"kind":"SERVICE_UNLOCK","ref":"LOUNGES:PREMIUM","value":null}]}""".formatted(PLAYER));
        assertThat(calls).isEmpty();
    }
}
