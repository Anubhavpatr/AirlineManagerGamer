package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.application.port.out.RunwayCategories;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;

/**
 * Finds a player's active route in the replica and makes sure its runway categories are known:
 * the first time, they are looked up in the World context (outside any transaction: a remote call
 * with the caller's token, ADR 0001 / 0011) and then stored on the replica row.
 */
public class RouteResolver {

    private final RouteReplica replica;
    private final RunwayCategories runwayCategories;
    private final RouteCategoryStore store;

    public RouteResolver(RouteReplica replica, RunwayCategories runwayCategories, RouteCategoryStore store) {
        this.replica = replica;
        this.runwayCategories = runwayCategories;
        this.store = store;
    }

    /**
     * @throws RouteNotActiveException       unknown, closed, or another player's route
     * @throws AirportsUnavailableException categories unknown and world-service unreachable
     */
    public OwnedRoute activeRouteWithCategories(PlayerId playerId, RouteId routeId) {
        OwnedRoute route = replica.findById(routeId).filter(r -> r.isActiveFor(playerId))
                .orElseThrow(() -> new RouteNotActiveException("Route " + routeId + " is not an active route of this player"));
        if (route.hasCategories()) {
            return route;
        }
        RunwayCategory from = lookUp(route.from());
        RunwayCategory to = lookUp(route.to());
        store.storeCategories(routeId, from, to);
        return route.withCategories(from, to);
    }

    private RunwayCategory lookUp(Iata iata) {
        return runwayCategories.categoryOf(iata).orElseThrow(() -> new AirportsUnavailableException(
                "The World context knows no airport " + iata));
    }
}
