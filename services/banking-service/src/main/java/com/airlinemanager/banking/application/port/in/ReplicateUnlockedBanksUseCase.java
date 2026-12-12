package com.airlinemanager.banking.application.port.in;

/** Fills the {@code unlocked_bank} replica from {@code BANK_UNLOCK} effects. */
public interface ReplicateUnlockedBanksUseCase {

    /** @return how many banks were newly unlocked, or a duplicate */
    Outcome researchCompleted(ResearchCompletedFact fact);

    record Outcome(boolean duplicate, int unlocked, int ignored) {
    }
}
