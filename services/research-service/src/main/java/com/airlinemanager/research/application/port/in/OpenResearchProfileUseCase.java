package com.airlinemanager.research.application.port.in;

/** Opens a player's research profile and budget cursor on {@code PlayerCreated}. Idempotent. */
public interface OpenResearchProfileUseCase {

    Outcome playerCreated(PlayerCreatedFact fact);

    enum Outcome { OPENED, ALREADY_OPEN, DUPLICATE_EVENT }
}
