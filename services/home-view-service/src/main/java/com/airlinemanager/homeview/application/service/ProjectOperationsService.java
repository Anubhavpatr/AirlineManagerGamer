package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.DailyResultSettledFact;
import com.airlinemanager.homeview.application.port.in.DailyResultUnpaidFact;
import com.airlinemanager.homeview.application.port.in.ProjectOperationsUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.HomeOperationsRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * Inbox check first (a duplicate never locks), then lock the player's daily result, load or start
 * empty, apply, and save only if the event was not stale. One lock per transaction.
 */
public class ProjectOperationsService implements ProjectOperationsUseCase {

    private final HomeOperationsRepository operations;
    private final ProcessedEvents processedEvents;

    public ProjectOperationsService(HomeOperationsRepository operations, ProcessedEvents processedEvents) {
        this.operations = operations;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public ProjectionOutcome dailyResultSettled(DailyResultSettledFact f) {
        return project(f.eventId(), f.playerId(),
                o -> o.settled(f.gameDay(), f.revenue(), f.costs(), f.profit(), f.structuralProfit(), f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome dailyResultUnpaid(DailyResultUnpaidFact f) {
        return project(f.eventId(), f.playerId(), o -> o.unpaid(f.gameDay(), f.amount(), f.profit(),
                f.revenue(), f.costs(), f.structuralProfit(), f.occurredAt()));
    }

    private ProjectionOutcome project(UUID eventId, PlayerId playerId, Predicate<HomeOperations> apply) {
        if (!processedEvents.markProcessed(eventId)) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        operations.lockForProjection(playerId);
        HomeOperations current = operations.findById(playerId).orElseGet(() -> HomeOperations.empty(playerId));
        if (!apply.test(current)) {
            return ProjectionOutcome.STALE_EVENT;
        }
        operations.save(current);
        return ProjectionOutcome.APPLIED;
    }
}
