package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase.Outcome;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact.Effect;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReplicateUnlockedBanksServiceTest {

    private static final PlayerId PLAYER = PlayerId.of("55555555-5555-5555-5555-555555555555");
    private final InMemoryFakes.Unlocked unlocked = new InMemoryFakes.Unlocked();
    private final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    private final ReplicateUnlockedBanksService service = new ReplicateUnlockedBanksService(unlocked,
            new InMemoryFakes.Catalogue(), inbox);

    private static ResearchCompletedFact fact(String researchId, List<Effect> effects) {
        return new ResearchCompletedFact(UUID.randomUUID(), Instant.parse("2026-05-01T10:00:00Z"), PLAYER, researchId,
                effects);
    }

    @Test
    void bankUnlockAmongSeveralEffectsIsReplicated() {
        Outcome outcome = service.researchCompleted(fact("GEN-BANK-2", List.of(
                new Effect("AUDIT_DISCOUNT_PERCENT", null, 10L),
                new Effect("BANK_UNLOCK", "NORTHLINE", null),
                new Effect("SOMETHING_NEW", "X", 3L))));
        assertThat(outcome).isEqualTo(new Outcome(false, 1, 0));
        assertThat(unlocked.findByPlayer(PLAYER)).containsExactly(new BankId("NORTHLINE"));
    }

    @Test
    void missingRefFallsBackToTheResearchId() {
        assertThat(service.researchCompleted(fact("GEN-BANK-1", List.of(new Effect("BANK_UNLOCK", null, null))))
                .unlocked()).isEqualTo(1);
        assertThat(unlocked.findByPlayer(PLAYER)).containsExactly(new BankId("HARBOUR"));
    }

    @Test
    void unknownBanksStarterBankAndNoEffectsAreIgnored() {
        assertThat(service.researchCompleted(fact("GEN-X", List.of(new Effect("BANK_UNLOCK", "NOSUCHBANK", null),
                new Effect("BANK_UNLOCK", "MINIBANK", null))))).isEqualTo(new Outcome(false, 0, 2));
        assertThat(service.researchCompleted(fact("GEN-X", List.of()))).isEqualTo(new Outcome(false, 0, 0));
        assertThat(service.researchCompleted(fact(null, null))).isEqualTo(new Outcome(false, 0, 0));
        assertThat(service.researchCompleted(fact("GEN-X", Arrays.asList((Effect) null)))).isEqualTo(
                new Outcome(false, 0, 0));
        assertThat(unlocked.findByPlayer(PLAYER)).isEmpty();
    }

    @Test
    void redeliveryAndRepeatedUnlockAreIdempotent() {
        ResearchCompletedFact fact = fact("GEN-BANK-3", List.of(new Effect("BANK_UNLOCK", "SUMMIT", null)));
        assertThat(service.researchCompleted(fact).unlocked()).isEqualTo(1);
        assertThat(service.researchCompleted(fact).duplicate()).isTrue();
        assertThat(service.researchCompleted(fact("GEN-BANK-3", List.of(new Effect("BANK_UNLOCK", "SUMMIT", null))))
                .unlocked()).isZero();
    }
}
