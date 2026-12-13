package com.airlinemanager.progression.application.port.in;

/** Caches the World's clock settings in the database (never in memory). */
public interface CacheGameClockUseCase {

    Outcome gameWorldStarted(GameWorldStartedFact fact);

    enum Outcome { APPLIED, STALE_EVENT, DUPLICATE_EVENT }
}
