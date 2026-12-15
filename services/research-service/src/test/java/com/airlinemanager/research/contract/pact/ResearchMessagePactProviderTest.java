package com.airlinemanager.research.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.research.domain.event.BudgetCreditRequested;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Provider verification of research-service's messages (round 9 brief P-c): every interaction a consumer
 * pact names is built from the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and
 * enveloped as the outbox relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("research-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class ResearchMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("research-service",
            "com.airlinemanager.research.adapter.out.messaging.OutboxDomainEventPublisher");
    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    static MessageAndMetadata completed(String researchId, Track track, int level, Effect... effects) {
        return WIRE.message(new ResearchCompleted(UUID.randomUUID(), AT, PLAYER, ResearchId.of(researchId), track,
                level, AT, List.of(effects)));
    }

    // progression-service (round 9): characteristic points

    @PactVerifyProvider("research.ResearchCompleted v1: characteristic points")
    MessageAndMetadata characteristicPoints() {
        return completed("GEN-BONUS-1", Track.GENERAL, 1, Effect.of(EffectKind.CHARACTERISTIC_POINTS, null, 50L));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: no characteristic points")
    MessageAndMetadata noCharacteristicPoints() {
        return completed("GEN-TEAM-1", Track.GENERAL, 1, Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 10L));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: aircraft unlock")
    MessageAndMetadata aircraftUnlock() {
        return completed("AIR-MR-170", Track.AIRCRAFT, 1, Effect.of(EffectKind.AIRCRAFT_UNLOCK, "MR-170", null));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: no aircraft effect")
    MessageAndMetadata noAircraftEffect() {
        return completed("GEN-TEAM-1", Track.GENERAL, 1, Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 10L));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: unknown kind")
    MessageAndMetadata unknownKind() {
        return completed("GEN-CARGO-1", Track.GENERAL, 1, Effect.of(EffectKind.CARGO_UNLOCKED, null, null));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: audit discount")
    MessageAndMetadata auditDiscount() {
        return completed("GEN-TEAM-2", Track.GENERAL, 2, Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 20L));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: simulation discount")
    MessageAndMetadata simulationDiscount() {
        return completed("GEN-OFFICE-1", Track.GENERAL, 1,
                Effect.of(EffectKind.SIMULATION_DISCOUNT_PERCENT, null, 15L));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: bank unlock")
    MessageAndMetadata bankUnlock() {
        return completed("GEN-BANK-1", Track.GENERAL, 1, Effect.of(EffectKind.BANK_UNLOCK, "HARBOUR", null));
    }

    // operations-service (round 11, ADR 0038): service unlocks

    @PactVerifyProvider("research.ResearchCompleted v1: service unlock")
    MessageAndMetadata serviceUnlock() {
        return completed("SRV-LOUNGES-PREMIUM", Track.SERVICES, 1,
                Effect.of(EffectKind.SERVICE_UNLOCK, "LOUNGES:PREMIUM", null));
    }

    // fleet-service (round 11, ADR 0038 / 0039): the multiple-purchase discount cap (consumer test by the fleet agent)

    @PactVerifyProvider("research.ResearchCompleted v1: purchase discount cap")
    MessageAndMetadata purchaseDiscountCap() {
        return completed("GEN-FLEET-1", Track.GENERAL, 2, Effect.of(EffectKind.PURCHASE_DISCOUNT_CAP_BP, null, 800L));
    }

    // staff-service (round 13, ADR 0045): hiring and training discounts, the manager cover

    @PactVerifyProvider("research.ResearchCompleted v1: staff perks")
    MessageAndMetadata staffPerks() {
        return completed("GEN-STAFF-1", Track.GENERAL, 1, Effect.of(EffectKind.HIRING_DISCOUNT_PERCENT, null, 20L));
    }

    // cargo-service (round 13, ADR 0044 and 0045): the cargo option and the cargo services (both sides at once)

    @PactVerifyProvider("research.ResearchCompleted v1: cargo unlocked")
    MessageAndMetadata cargoUnlocked() {
        return completed("GEN-CARGO-1", Track.GENERAL, 1, Effect.of(EffectKind.CARGO_UNLOCKED, null, null));
    }

    @PactVerifyProvider("research.ResearchCompleted v1: cargo service unlock")
    MessageAndMetadata cargoServiceUnlock() {
        return completed("CRG-SVC-COLD_CHAIN", Track.CARGO, 1,
                Effect.of(EffectKind.CARGO_SERVICE_UNLOCK, "COLD_CHAIN:BUDGET", null),
                Effect.of(EffectKind.CARGO_SERVICE_UNLOCK, "COLD_CHAIN:PREMIUM", null));
    }

    // wallet-service: money requests (one interaction per reason and currency). research.refund in R$ is also sent
    // by LabRefundRequested with the same payload shape; one interaction covers both.

    static final PlayerId MONEY_PLAYER = PlayerId.of("55555555-6666-7777-8888-999999999999");
    static final RequestId REQUEST = RequestId.of("66666666-7777-8888-9999-aaaaaaaaaaaa");

    @PactVerifyProvider("wallet.CreditRequested v1: research.budget in RESEARCH_POINTS")
    MessageAndMetadata researchBudget() {
        return WIRE.message(new BudgetCreditRequested(UUID.randomUUID(), AT, MONEY_PLAYER, LocalDate.of(2026, 12, 14),
                REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: research.purchase in RESEARCH_POINTS")
    MessageAndMetadata researchPurchase() {
        return WIRE.message(new ResearchPaymentRequested(UUID.randomUUID(), AT, MONEY_PLAYER,
                ResearchId.of("AIR-MR-170"), REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: research.refund in RESEARCH_POINTS")
    MessageAndMetadata researchRefund() {
        return WIRE.message(new ResearchRefundRequested(UUID.randomUUID(), AT, MONEY_PLAYER,
                ResearchId.of("AIR-MR-170"), REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: lab.convert in RESEARCH_POINTS")
    MessageAndMetadata labConvertDebit() {
        return WIRE.message(new LabDebitRequested(UUID.randomUUID(), AT, ConversionId.newId(), MONEY_PLAYER, REQUEST,
                125_000));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: lab.convert in CASH")
    MessageAndMetadata labConvertCredit() {
        return WIRE.message(new LabCreditRequested(UUID.randomUUID(), AT, ConversionId.newId(), MONEY_PLAYER, REQUEST,
                125_000));
    }
}
