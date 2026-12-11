package com.airlinemanager.fleet.application.port.in;

/** Caches the World context's clock settings. Idempotent and order-tolerant (older events are ignored). */
public interface CacheGameClockUseCase {

    Outcome gameWorldStarted(GameWorldStartedFact fact);

    enum Outcome {
        APPLIED,
        STALE_EVENT,
        DUPLICATE_EVENT
    }
}
