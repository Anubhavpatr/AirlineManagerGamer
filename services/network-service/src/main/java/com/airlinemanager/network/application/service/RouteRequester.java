package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.PricingRule;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * The transactional half of opening a route: pair lock, uniqueness check, new route, and its two
 * outbox rows ({@code network.RouteOpeningRequested} and {@code wallet.DebitRequested}), all in one
 * transaction. A separate bean so {@link OpenRouteService} can look airports up before it starts.
 */
public class RouteRequester {

    private final RouteRepository routes;
    private final DomainEventPublisher eventPublisher;
    private final PricingRule pricing;
    private final Clock clock;

    public RouteRequester(RouteRepository routes, DomainEventPublisher eventPublisher, PricingRule pricing,
                          Clock clock) {
        this.routes = routes;
        this.eventPublisher = eventPublisher;
        this.pricing = pricing;
        this.clock = clock;
    }

    @Transactional
    public RouteView request(PlayerId playerId, AirportRef origin, AirportRef destination) {
        AirportPair pair = AirportPair.of(origin.iata(), destination.iata());
        // Lock first: a concurrent request for the same pair waits here until this one commits,
        // then sees its route in the check below.
        routes.lockPair(playerId, pair);
        if (routes.existsPendingOrActive(playerId, pair)) {
            throw new RouteAlreadyExistsException(pair);
        }

        Route route = Route.request(RouteId.newId(), playerId, origin, destination, pricing, RequestId.newId(),
                clock.instant());
        routes.save(route);
        eventPublisher.publish(route.pullDomainEvents());
        return RouteView.of(route);
    }
}
