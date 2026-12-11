package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.fleet.application.port.in.GameWorldStartedFact;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.domain.model.GameClock;
import org.springframework.transaction.annotation.Transactional;

/** Same rules as home-view's game clock projection (ADR 0005). */
public class CacheGameClockService implements CacheGameClockUseCase {

    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public CacheGameClockService(GameClockRepository clocks, ProcessedEvents processedEvents) {
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    /** Inbox check first (duplicates never lock), then lock, then replace unless stale. */
    @Override
    @Transactional
    public Outcome gameWorldStarted(GameWorldStartedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        clocks.lockForProjection();
        if (clocks.find().filter(current -> current.isNewerThan(f.occurredAt())).isPresent()) {
            return Outcome.STALE_EVENT;
        }
        clocks.save(new GameClock(f.gameEpoch(), f.startedAt(), f.speed(), f.occurredAt()));
        return Outcome.APPLIED;
    }
}
