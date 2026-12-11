package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * The shared projection steps, run inside the caller's transaction: inbox check, lock, load or
 * start empty, apply, save if applied.
 */
final class Projector {

    private final HomeDashboardRepository dashboards;
    private final ProcessedEvents processedEvents;

    Projector(HomeDashboardRepository dashboards, ProcessedEvents processedEvents) {
        this.dashboards = dashboards;
        this.processedEvents = processedEvents;
    }

    /** @param apply applies the event; returns false if it was stale */
    ProjectionOutcome project(UUID eventId, PlayerId playerId, Predicate<HomeDashboard> apply) {
        if (!processedEvents.markProcessed(eventId)) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        dashboards.lockForProjection(playerId);
        HomeDashboard dashboard = dashboards.findById(playerId).orElseGet(() -> HomeDashboard.empty(playerId));
        if (!apply.test(dashboard)) {
            return ProjectionOutcome.STALE_EVENT;
        }
        dashboards.save(dashboard);
        return ProjectionOutcome.APPLIED;
    }
}
