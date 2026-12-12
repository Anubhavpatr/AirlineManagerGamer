package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;
import com.airlinemanager.network.domain.model.RoutePricing;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * The transactional half of opening a route: the hub row lock, the pair lock and uniqueness check,
 * the hub's route count, the new route and its two outbox rows ({@code network.RouteOpeningRequested}
 * and {@code wallet.DebitRequested}), all in one transaction. A separate bean so
 * {@link OpenRouteService} can look airports up before it starts.
 *
 * <p>The hub row is taken with {@code PESSIMISTIC_WRITE} but not changed: it serialises route
 * requests at one hub, so the second of two simultaneous requests counts the first one's pending
 * route and gets the next (smaller) discount (ADR 0015). Lock order: hub row, then pair.
 *
 * <p>{@code marketSizes} were looked up by the caller before the transaction (ADR 0023, rule R2).
 */
public class RouteRequester {

    private final RouteRepository routes;
    private final HubRepository hubs;
    private final DomainEventPublisher eventPublisher;
    private final RoutePricing pricing;
    private final Clock clock;

    public RouteRequester(RouteRepository routes, HubRepository hubs, DomainEventPublisher eventPublisher,
                          RoutePricing pricing, Clock clock) {
        this.routes = routes;
        this.hubs = hubs;
        this.eventPublisher = eventPublisher;
        this.pricing = pricing;
        this.clock = clock;
    }

    @Transactional
    public RouteView request(PlayerId playerId, Hub activeHub, AirportRef destination, RouteMarketSizes marketSizes) {
        HubId hubId = activeHub.id();
        Hub hub = hubs.findByIdForUpdate(hubId)
                .filter(h -> h.isOwnedBy(playerId) && h.isActive())
                .orElseThrow(() -> new HubRequiredException(activeHub.iata()));
        AirportRef origin = hub.airport().ref();
        AirportPair pair = AirportPair.of(origin.iata(), destination.iata());
        // A concurrent request for the same pair waits here until this one commits, then sees its route.
        routes.lockPair(playerId, pair);
        if (routes.existsPendingOrActive(playerId, pair)) {
            throw new RouteAlreadyExistsException(pair);
        }

        int routesOpenedAtHub = routes.countOpenedAtHub(hubId);
        Route route = Route.request(RouteId.newId(), playerId, hubId, origin, destination, pricing,
                routesOpenedAtHub, RequestId.newId(), clock.instant(), marketSizes);
        routes.save(route);
        eventPublisher.publish(route.pullDomainEvents());
        return RouteView.of(route);
    }
}
