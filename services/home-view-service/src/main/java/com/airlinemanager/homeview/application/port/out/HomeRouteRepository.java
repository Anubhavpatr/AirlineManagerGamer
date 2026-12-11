package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.RouteProjection;

import java.util.List;
import java.util.Optional;

/** The projected routes: open routes and the tombstones of closed ones. */
public interface HomeRouteRepository {

    /** Open or closed; empty if nothing was projected for this route yet. */
    Optional<RouteProjection> findById(RouteId routeId);

    /**
     * Pessimistic lock on one route, held until the transaction ends (ADR 0001). The route may
     * have no row yet, so the lock is an advisory lock on the route id.
     */
    void lockForProjection(RouteId routeId);

    /** Stores an open route, or deletes it and stores its tombstone when closed. */
    void save(RouteProjection projection);

    /** Ordered by origin, destination and id. */
    List<HomeRoute> findOpenByPlayer(PlayerId playerId);
}
