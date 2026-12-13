package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.domain.model.MarketEstimator;
import com.airlinemanager.operations.domain.model.RouteMarket;

import java.time.Duration;

/**
 * Builds the market view of a route: the estimate at the current fares with the open segments and, since round 9,
 * the player's characteristics and spending level of the current game day ({@link TodayEffects}). Reads only.
 */
public class MarketViews {

    private final FlownAircraftReplica replica;
    private final MarketEstimator estimator;
    private final Duration cooldown;
    private final TodayEffects todayEffects;

    public MarketViews(FlownAircraftReplica replica, MarketEstimator estimator, Duration cooldown) {
        this(replica, estimator, cooldown, TodayEffects.NEUTRAL);
    }

    public MarketViews(FlownAircraftReplica replica, MarketEstimator estimator, Duration cooldown,
                       TodayEffects todayEffects) {
        this.replica = replica;
        this.estimator = estimator;
        this.cooldown = cooldown;
        this.todayEffects = todayEffects;
    }

    public MarketView of(RouteMarket market) {
        return new MarketView(market.routeId(), market.from(), market.to(), market.terms().distanceKm(),
                estimator.estimate(market.terms(), market.fares(), replica.findOpenByRoute(market.routeId()),
                        todayEffects.of(market.playerId())),
                market.faresChangeableAt(cooldown));
    }
}
