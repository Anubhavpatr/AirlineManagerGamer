package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class ProjectWalletService implements ProjectWalletUseCase {

    private final Projector projector;
    private final Clock clock;

    public ProjectWalletService(HomeDashboardRepository dashboards, ProcessedEvents processedEvents, Clock clock) {
        this.projector = new Projector(dashboards, processedEvents);
        this.clock = clock;
    }

    @Override
    @Transactional
    public ProjectionOutcome walletOpened(WalletOpenedFact f) {
        return projector.project(f.eventId(), f.playerId(), dashboard ->
                dashboard.walletOpened(f.balances(), f.occurredAt(), clock.instant()));
    }
}
