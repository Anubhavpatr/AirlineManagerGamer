package com.airlinemanager.research.adapter.out.messaging;

import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.research.domain.Fixtures;
import com.airlinemanager.research.domain.event.BudgetCreditRequested;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.LabRefundRequested;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.event.ResearchStarted;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.Track;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The published language of research-service: topics, event types, keys and the exact JSON of
 * {@code ResearchCompleted} v1 and {@code ResearchStarted} v1 (brief section A), and the wallet commands.
 * The JSON strings here are the ones fleet-service and operations-service use in their contract tests.
 */
class OutboxDomainEventPublisherTest {

    static final PlayerId PLAYER = Fixtures.PLAYER;
    static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");
    static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void researchCompletedHasTheFrozenJson() throws Exception {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new ResearchCompleted(UUID.randomUUID(), AT,
                PLAYER, ResearchId.of("GEN-TEAM-2"), Track.GENERAL, 2, AT,
                List.of(Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 20L))));
        assertThat(m.topic()).isEqualTo("research.research.events.v1");
        assertThat(m.eventType()).isEqualTo("research.ResearchCompleted");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(JSON.writeValueAsString(m.payload())).isEqualTo("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"GEN-TEAM-2","track":"GENERAL",\
                "level":2,"completedAt":"2026-12-14T10:00:00Z",\
                "effects":[{"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":20}]}""");
    }

    @Test
    void anAircraftUnlockCarriesTheModelAsRef() throws Exception {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new ResearchCompleted(UUID.randomUUID(), AT,
                PLAYER, ResearchId.of("AIR-MR-170"), Track.AIRCRAFT, 1, AT,
                List.of(Effect.of(EffectKind.AIRCRAFT_UNLOCK, "MR-170", null))));
        assertThat(JSON.writeValueAsString(m.payload())).isEqualTo("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"AIR-MR-170","track":"AIRCRAFT",\
                "level":1,"completedAt":"2026-12-14T10:00:00Z",\
                "effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"MR-170","value":null}]}""");
    }

    @Test
    void researchStartedHasTheFrozenJson() throws Exception {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new ResearchStarted(UUID.randomUUID(), AT,
                PLAYER, ResearchId.of("GEN-LAB-1"), AT, AT.plusSeconds(300)));
        assertThat(m.topic()).isEqualTo("research.research.events.v1");
        assertThat(m.eventType()).isEqualTo("research.ResearchStarted");
        assertThat(JSON.writeValueAsString(m.payload())).isEqualTo("""
                {"playerId":"11111111-2222-3333-4444-555555555555","researchId":"GEN-LAB-1",\
                "startedAt":"2026-12-14T10:00:00Z","completesAt":"2026-12-14T10:05:00Z"}""");
    }

    @Test
    void moneyRequestsUseTheWalletLanguageAndResearchReasons() {
        RequestId request = RequestId.newId();
        ConversionId conversion = ConversionId.newId();
        assertMoney(new BudgetCreditRequested(UUID.randomUUID(), AT, PLAYER, LocalDate.of(2031, 1, 5), request,
                300_000), "wallet.CreditRequested", "RESEARCH_POINTS", 300_000, "research.budget", request);
        assertMoney(new ResearchPaymentRequested(UUID.randomUUID(), AT, PLAYER, ResearchId.of("GEN-LAB-1"), request,
                500_000), "wallet.DebitRequested", "RESEARCH_POINTS", 500_000, "research.purchase", request);
        assertMoney(new LabDebitRequested(UUID.randomUUID(), AT, conversion, PLAYER, request, 200_000),
                "wallet.DebitRequested", "RESEARCH_POINTS", 200_000, "lab.convert", request);
        assertMoney(new LabCreditRequested(UUID.randomUUID(), AT, conversion, PLAYER, request, 150_000),
                "wallet.CreditRequested", "CASH", 150_000, "lab.convert", request);
        OutboxMessage refund = OutboxDomainEventPublisher.toOutboxMessage(new LabRefundRequested(UUID.randomUUID(), AT,
                conversion, PLAYER, request, 200_000));
        assertThat(((MoneyRequestPayloadV1) refund.payload()).reason()).isEqualTo("research.refund");
    }

    @Test
    void aResearchRefundIsACreditOfResearchPoints() {
        RequestId refund = RequestId.newId();
        assertMoney(new ResearchRefundRequested(UUID.randomUUID(), AT, PLAYER, ResearchId.of("GEN-LAB-1"), refund,
                500_000), "wallet.CreditRequested", "RESEARCH_POINTS", 500_000, "research.refund", refund);
    }

    private static void assertMoney(com.airlinemanager.domaincore.DomainEvent event, String type, String currency,
                                    long amount, String reason, RequestId request) {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(event);
        assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(m.eventType()).isEqualTo(type);
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new MoneyRequestPayloadV1(request.toString(), PLAYER.toString(), currency,
                amount, reason));
    }
}
