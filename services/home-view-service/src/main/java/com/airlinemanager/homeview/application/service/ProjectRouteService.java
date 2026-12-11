package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.ProjectRouteUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RouteClosedFact;
import com.airlinemanager.homeview.application.port.in.RouteOpenedFact;
import com.airlinemanager.homeview.application.port.out.HomeRouteRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.RouteProjection;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Predicate;

/** Inbox check first (duplicates never lock), then lock the route, load or start unknown, apply, save. */
public class ProjectRouteService implements ProjectRouteUseCase {

    private final HomeRouteRepository routes;
    private final ProcessedEvents processedEvents;

    public ProjectRouteService(HomeRouteRepository routes, ProcessedEvents processedEvents) {
        this.routes = routes;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public ProjectionOutcome routeOpened(RouteOpenedFact f) {
        return project(f.eventId(), f.route().id(), route -> route.routeOpened(f.route(), f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome routeClosed(RouteClosedFact f) {
        return project(f.eventId(), f.routeId(), route -> route.routeClosed(f.playerId(), f.occurredAt()));
    }

    private ProjectionOutcome project(UUID eventId, RouteId routeId, Predicate<RouteProjection> apply) {
        if (!processedEvents.markProcessed(eventId)) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        routes.lockForProjection(routeId);
        RouteProjection route = routes.findById(routeId).orElseGet(() -> RouteProjection.unknown(routeId));
        if (!apply.test(route)) {
            return ProjectionOutcome.STALE_EVENT;
        }
        routes.save(route);
        return ProjectionOutcome.APPLIED;
    }
}
