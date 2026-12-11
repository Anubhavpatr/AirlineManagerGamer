package com.airlinemanager.homeview.application.port.in;

/** Caches the World context's clock settings. Idempotent and order-tolerant. */
public interface ProjectGameWorldUseCase {

    ProjectionOutcome gameWorldStarted(GameWorldStartedFact fact);
}
