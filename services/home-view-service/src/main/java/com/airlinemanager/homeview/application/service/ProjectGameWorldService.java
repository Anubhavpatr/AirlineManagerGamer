package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GameWorldStartedFact;
import com.airlinemanager.homeview.application.port.in.ProjectGameWorldUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.GameClock;
import org.springframework.transaction.annotation.Transactional;

public class ProjectGameWorldService implements ProjectGameWorldUseCase {

    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ProjectGameWorldService(GameClockRepository clocks, ProcessedEvents processedEvents) {
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    /** Inbox check first (duplicates never lock), then lock, then replace unless stale. */
    @Override
    @Transactional
    public ProjectionOutcome gameWorldStarted(GameWorldStartedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        clocks.lockForProjection();
        if (clocks.find().filter(current -> current.isNewerThan(f.occurredAt())).isPresent()) {
            return ProjectionOutcome.STALE_EVENT;
        }
        clocks.save(new GameClock(f.gameEpoch(), f.startedAt(), f.speed(), f.occurredAt()));
        return ProjectionOutcome.APPLIED;
    }
}
