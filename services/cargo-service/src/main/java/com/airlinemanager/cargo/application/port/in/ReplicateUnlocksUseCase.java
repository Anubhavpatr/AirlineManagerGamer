package com.airlinemanager.cargo.application.port.in;

/** What research has opened; opening cargo itself also starts the player's daily settlement. */
public interface ReplicateUnlocksUseCase {

    Outcome researchCompleted(CargoUnlocksFact fact);

    enum Outcome { APPLIED, NO_CHANGE, DUPLICATE_EVENT }
}
