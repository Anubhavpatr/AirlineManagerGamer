package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.ProcessedEvents;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Applies the {@code BANK_UNLOCK} effects of a completed research to the {@code unlocked_bank} replica
 * (brief sections A and B). Tolerant: unknown kinds are ignored; a missing or unknown {@code ref} falls
 * back to the bank whose {@code unlock_research_id} is the event's {@code researchId}; anything still
 * unknown is ignored. Idempotent: inbox by event id, then {@code INSERT … ON CONFLICT DO NOTHING}.
 */
public class ReplicateUnlockedBanksService implements ReplicateUnlockedBanksUseCase {

    public static final String BANK_UNLOCK = "BANK_UNLOCK";

    private final UnlockedBanks unlockedBanks;
    private final BankCatalogue catalogue;
    private final ProcessedEvents processedEvents;

    public ReplicateUnlockedBanksService(UnlockedBanks unlockedBanks, BankCatalogue catalogue,
                                         ProcessedEvents processedEvents) {
        this.unlockedBanks = unlockedBanks;
        this.catalogue = catalogue;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(ResearchCompletedFact fact) {
        if (!processedEvents.markProcessed(fact.eventId())) {
            return new Outcome(true, 0, 0);
        }
        int unlocked = 0;
        int ignored = 0;
        for (ResearchCompletedFact.Effect effect : fact.effects()) {
            if (effect == null || !BANK_UNLOCK.equals(effect.kind())) {
                continue; // other kinds belong to other contexts
            }
            Optional<Bank> bank = bankOf(effect, fact.researchId());
            if (bank.isEmpty() || bank.get().isStarter()) {
                ignored++;
                continue;
            }
            if (unlockedBanks.unlock(fact.playerId(), bank.get().id(), fact.researchId(), fact.occurredAt())) {
                unlocked++;
            }
        }
        return new Outcome(false, unlocked, ignored);
    }

    private Optional<Bank> bankOf(ResearchCompletedFact.Effect effect, String researchId) {
        Optional<Bank> byRef = BankId.tryParse(effect.ref()).flatMap(catalogue::findById);
        if (byRef.isPresent() || researchId == null) {
            return byRef;
        }
        return catalogue.findAll().stream().filter(b -> researchId.equals(b.unlockResearchId())).findFirst();
    }
}
