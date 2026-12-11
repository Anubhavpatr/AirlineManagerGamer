package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class CloseRouteService implements CloseRouteUseCase {

    private final RouteRepository routes;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public CloseRouteService(RouteRepository routes, DomainEventPublisher eventPublisher, Clock clock) {
        this.routes = routes;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void close(PlayerId playerId, RouteId routeId) {
        Route route = routes.findByIdForUpdate(routeId)
                .filter(r -> r.isOwnedBy(playerId))
                .orElseThrow(() -> new RouteNotFoundException(routeId.toString()));
        route.close(clock.instant());
        routes.save(route);
        eventPublisher.publish(route.pullDomainEvents());
    }
}
