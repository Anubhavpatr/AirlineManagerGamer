package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Optional;

/**
 * Fleet's copy of a player's route, built from network events (table {@code route_replica}; not an
 * aggregate). Runway categories are filled in later, the first time a player's request needs them
 * (ADR 0011). A route closed before Fleet saw it open is a tombstone: no airports, distance 0.
 */
public record OwnedRoute(RouteId id, PlayerId playerId, Iata from, Iata to, long distanceKm, RouteStatus status,
                         RunwayCategory fromCategory, RunwayCategory toCategory) {

    public static final String INVALID = "fleet.invalid_route";

    public OwnedRoute {
        Preconditions.requireNonNull(id, INVALID, "id is required");
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        Preconditions.require(status != RouteStatus.ACTIVE || (from != null && to != null), INVALID,
                "An active route has both airports");
        Preconditions.require((fromCategory == null) == (toCategory == null), INVALID,
                "Runway categories are known for both airports or for none");
    }

    public static OwnedRoute opened(RouteId id, PlayerId playerId, Iata from, Iata to, long distanceKm) {
        return new OwnedRoute(id, playerId, from, to, distanceKm, RouteStatus.ACTIVE, null, null);
    }

    /** A route closed before (or without) Fleet seeing it open: a later {@code RouteOpened} is ignored. */
    public static OwnedRoute tombstone(RouteId id, PlayerId playerId) {
        return new OwnedRoute(id, playerId, null, null, 0, RouteStatus.CLOSED, null, null);
    }

    public OwnedRoute closed() {
        return new OwnedRoute(id, playerId, from, to, distanceKm, RouteStatus.CLOSED, fromCategory, toCategory);
    }

    public OwnedRoute withCategories(RunwayCategory fromCategory, RunwayCategory toCategory) {
        return new OwnedRoute(id, playerId, from, to, distanceKm, status, fromCategory, toCategory);
    }

    public boolean isActiveFor(PlayerId player) {
        return status == RouteStatus.ACTIVE && playerId.equals(player);
    }

    public boolean hasCategories() {
        return fromCategory != null;
    }

    /** The lower of the two airports' categories, once known. */
    public Optional<RunwayCategory> runwayCategory() {
        return hasCategories() ? Optional.of(RunwayCategory.min(fromCategory, toCategory)) : Optional.empty();
    }
}
