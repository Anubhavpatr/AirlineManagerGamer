package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** {@link RouteMarket} aggregates with their fares history. */
public interface RouteMarketRepository {

    /** Advisory xact lock {@code operations.route_market:<routeId>}: serialises the first insert (open or tombstone). */
    void lockForReplication(RouteId routeId);

    Optional<RouteMarket> findById(RouteId routeId);

    /** {@code PESSIMISTIC_WRITE}. */
    Optional<RouteMarket> findByIdForUpdate(RouteId routeId);

    /** Plain read of several markets (settlement). */
    Map<RouteId, RouteMarket> findByIds(Collection<RouteId> routeIds);

    /** The player's open markets, oldest first. */
    List<RouteMarket> findOpenByPlayer(PlayerId playerId);

    void save(RouteMarket market);
}
