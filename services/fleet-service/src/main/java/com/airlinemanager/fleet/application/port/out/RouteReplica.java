package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.Optional;

/** Fleet's copy of the players' routes, built from network events (ADR 0011). */
public interface RouteReplica {

    /**
     * Transaction-scoped advisory lock on the route id, for the first insert of its replica row
     * (there is no row to lock yet). Take it before {@link #findByIdForUpdate}: lock order is
     * advisory key, then row (ADR 0019).
     */
    void lockForReplication(RouteId id);

    /** Plain read, no lock. */
    Optional<OwnedRoute> findById(RouteId id);

    /**
     * {@code SELECT … FOR SHARE}: taken while assigning, so a concurrent closure of the route waits
     * until the assignment committed (and then unassigns it), or the assignment sees {@code CLOSED}.
     */
    Optional<OwnedRoute> findByIdForShare(RouteId id);

    /** {@code SELECT … FOR UPDATE}: taken when the route changes (closure, categories). */
    Optional<OwnedRoute> findByIdForUpdate(RouteId id);

    /** Inserts or updates the row. */
    void save(OwnedRoute route);
}
