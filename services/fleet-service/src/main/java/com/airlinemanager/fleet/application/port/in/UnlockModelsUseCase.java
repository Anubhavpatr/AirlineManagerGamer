package com.airlinemanager.fleet.application.port.in;

/** Replicates the aircraft unlocks of {@code research.ResearchCompleted} (round 8, ADR 0028). */
public interface UnlockModelsUseCase {

    Outcome researchCompleted(ResearchCompletedFact fact);

    /**
     * @param duplicateEvent the event was already processed (nothing done)
     * @param unlocked       rows inserted
     * @param ignored        refs that name no gated model of the catalogue (malformed, unknown or open)
     */
    record Outcome(boolean duplicateEvent, int unlocked, int ignored) {
    }
}
