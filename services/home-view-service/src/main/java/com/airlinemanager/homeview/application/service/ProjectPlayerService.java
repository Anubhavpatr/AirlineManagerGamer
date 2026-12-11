package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.PlayerCreatedFact;
import com.airlinemanager.homeview.application.port.in.PlayerProfileUpdatedFact;
import com.airlinemanager.homeview.application.port.in.ProjectPlayerUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class ProjectPlayerService implements ProjectPlayerUseCase {

    private final Projector projector;
    private final Clock clock;

    public ProjectPlayerService(HomeDashboardRepository dashboards, ProcessedEvents processedEvents, Clock clock) {
        this.projector = new Projector(dashboards, processedEvents);
        this.clock = clock;
    }

    @Override
    @Transactional
    public ProjectionOutcome playerCreated(PlayerCreatedFact f) {
        return projector.project(f.eventId(), f.playerId(), dashboard ->
                dashboard.playerCreated(f.displayName(), f.avatarUrl(), f.rank(), f.occurredAt(), clock.instant()));
    }

    @Override
    @Transactional
    public ProjectionOutcome playerProfileUpdated(PlayerProfileUpdatedFact f) {
        return projector.project(f.eventId(), f.playerId(), dashboard ->
                dashboard.playerProfileUpdated(f.displayName(), f.avatarUrl(), f.occurredAt(), clock.instant()));
    }
}
