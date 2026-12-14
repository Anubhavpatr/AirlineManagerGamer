package com.airlinemanager.progression.application.port.in;

/** Keeps the display-name replica (newest event wins). */
public interface ReplicatePlayerNameUseCase {

    enum Outcome { APPLIED, STALE_EVENT, DUPLICATE_EVENT }

    Outcome playerName(PlayerNameFact fact);
}
