package com.airlinemanager.network.application.port.out;

import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface RouteRepository {

    /**
     * Transaction-scoped lock on (player, airport pair): blocks while another transaction requests a
     * route for the same pair. Call before {@link #existsPendingOrActive} (ADR 0001).
     */
    void lockPair(PlayerId playerId, AirportPair pair);

    /** {@code true} if the player has a {@code PENDING_PAYMENT} or {@code ACTIVE} route for the pair. */
    boolean existsPendingOrActive(PlayerId playerId, AirportPair pair);

    /**
     * Routes opened at the hub so far, {@code n} of the discount curve (ADR 0015): its routes in
     * {@code PENDING_PAYMENT}, {@code ACTIVE} or {@code CLOSED}. Read under the hub's row lock when
     * the result decides a price.
     */
    int countOpenedAtHub(HubId hubId);

    /** For each of the player's hubs with active routes: their number and total length. */
    Map<HubId, HubRouteStats> activeRouteStatsByHub(PlayerId playerId);

    /** Plain read, no lock. For queries. */
    Optional<Route> findById(RouteId id);

    /** {@code SELECT … FOR UPDATE}: for use cases that change the route (ADR 0001). */
    Optional<Route> findByIdForUpdate(RouteId id);

    /** The route whose debit request id this is, locked with {@code PESSIMISTIC_WRITE}. */
    Optional<Route> findByDebitRequestIdForUpdate(RequestId requestId);

    /** Every route of the player, newest first. */
    List<Route> findByPlayer(PlayerId playerId);

    /** Ids of routes still {@code PENDING_PAYMENT} that were requested at or before {@code cutoff}, oldest first. */
    List<RouteId> findPendingRequestedAtOrBefore(Instant cutoff, int limit);

    /**
     * Claims up to {@code limit} of the oldest {@code PENDING_PAYMENT} rows requested at or before
     * {@code cutoff} with {@code FOR UPDATE SKIP LOCKED}: rows locked by another transaction (another
     * replica's job, a wallet answer) are skipped, so concurrent runs take disjoint rows. Must be called
     * inside the transaction that changes them (ADR 0019).
     */
    List<Route> findOverdueForUpdateSkipLocked(Instant cutoff, int limit);

    /**
     * Inserts or updates the route.
     *
     * @throws com.airlinemanager.network.domain.exception.RouteAlreadyExistsException if the unique
     *         index on (player, pair) for pending and active routes rejects it (backstop to the lock)
     */
    Route save(Route route);
}
