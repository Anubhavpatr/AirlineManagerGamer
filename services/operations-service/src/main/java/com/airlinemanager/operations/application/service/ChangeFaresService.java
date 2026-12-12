package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.ChangeFaresUseCase;
import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Load the market ({@code PESSIMISTIC_WRITE}) → change fares → save → publish {@code FaresChanged}. One lock. */
public class ChangeFaresService implements ChangeFaresUseCase {

    private final RouteMarketRepository markets;
    private final MarketViews views;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final DemandModel demand;
    private final Duration cooldown;
    private final Clock clock;

    public ChangeFaresService(RouteMarketRepository markets, MarketViews views, DomainEventPublisher eventPublisher,
                              GameClockRepository clocks, DemandModel demand, Duration cooldown, Clock clock) {
        this.markets = markets;
        this.views = views;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.demand = demand;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    @Override
    @Transactional
    public MarketView changeFares(PlayerId playerId, RouteId routeId, Fares fares) {
        RouteMarket market = markets.findByIdForUpdate(routeId)
                .filter(m -> m.isOwnedBy(playerId) && !m.isTombstone())
                .orElseThrow(() -> new RouteMarketNotFoundException(routeId));
        Instant now = clock.instant();
        if (market.changeFares(fares, demand, cooldown, clocks.current().gameTimeAt(now), now)) {
            markets.save(market);
            eventPublisher.publish(market.pullDomainEvents());
        }
        return views.of(market);
    }
}
