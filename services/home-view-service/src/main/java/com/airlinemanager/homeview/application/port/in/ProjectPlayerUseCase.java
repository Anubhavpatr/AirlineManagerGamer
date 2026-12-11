package com.airlinemanager.homeview.application.port.in;

/** Projects Player context events into the dashboard. Idempotent and order-tolerant. */
public interface ProjectPlayerUseCase {

    ProjectionOutcome playerCreated(PlayerCreatedFact fact);

    ProjectionOutcome playerProfileUpdated(PlayerProfileUpdatedFact fact);
}
