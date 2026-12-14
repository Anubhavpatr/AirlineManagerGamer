package com.airlinemanager.fleet.application.port.in;

/**
 * Replicates what fleet takes from {@code research.ResearchCompleted}: the aircraft unlocks (round 8, ADR 0028)
 * and the purchase discount cap (round 11, ADR 0039), in one transaction with one inbox row.
 */
public interface UnlockModelsUseCase {

    Outcome researchCompleted(ResearchCompletedFact fact);

    /**
     * @param duplicateEvent the event was already processed (nothing done)
     * @param unlocked       rows inserted
     * @param ignored        refs that name no gated model of the catalogue (malformed, unknown or open)
     * @param capRaised      the player's purchase discount cap was raised
     */
    record Outcome(boolean duplicateEvent, int unlocked, int ignored, boolean capRaised) {

        public Outcome(boolean duplicateEvent, int unlocked, int ignored) {
            this(duplicateEvent, unlocked, ignored, false);
        }
    }
}
