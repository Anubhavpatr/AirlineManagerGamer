package com.airlinemanager.research.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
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
}
