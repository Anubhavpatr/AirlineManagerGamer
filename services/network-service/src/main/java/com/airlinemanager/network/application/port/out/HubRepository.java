package com.airlinemanager.network.application.port.out;

import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface HubRepository {

    /**
     * Transaction-scoped lock on the player's hubs: blocks while another transaction buys a hub for
     * the same player. Call before {@link #existsOwned} and {@link #countOwned} (ADR 0001, ADR 0015).
     */
    void lockPlayerHubs(PlayerId playerId);

    /** {@code true} if the player has a {@code PENDING_PAYMENT} or {@code ACTIVE} hub at {@code iata}. */
    boolean existsOwned(PlayerId playerId, Iata iata);

    /** The player's {@code PENDING_PAYMENT} and {@code ACTIVE} hubs: "hubs owned" for the price. */
    int countOwned(PlayerId playerId);

    /** Plain read, no lock. */
    Optional<Hub> findById(HubId id);

    /** {@code SELECT … FOR UPDATE} (ADR 0001). Opening a route takes its hub this way (ADR 0015). */
    Optional<Hub> findByIdForUpdate(HubId id);

    /** The player's {@code ACTIVE} hub at {@code iata}, no lock. */
    Optional<Hub> findActiveByPlayerAndIata(PlayerId playerId, Iata iata);

    /** The hub whose debit request id this is, locked with {@code PESSIMISTIC_WRITE}. */
    Optional<Hub> findByDebitRequestIdForUpdate(RequestId requestId);

    /** Every hub of the player, every status, oldest first. */
    List<Hub> findByPlayer(PlayerId playerId);

    /** Ids of hubs still {@code PENDING_PAYMENT} requested at or before {@code cutoff}, oldest first. */
    List<HubId> findPendingRequestedAtOrBefore(Instant cutoff, int limit);

    /**
     * Claims up to {@code limit} of the oldest {@code PENDING_PAYMENT} rows requested at or before
     * {@code cutoff} with {@code FOR UPDATE SKIP LOCKED}: rows locked by another transaction (another
     * replica's job, a wallet answer) are skipped, so concurrent runs take disjoint rows. Must be called
     * inside the transaction that changes them (ADR 0019).
     */
    List<Hub> findOverdueForUpdateSkipLocked(Instant cutoff, int limit);

    /**
     * Inserts or updates the hub.
     *
     * @throws com.airlinemanager.network.domain.exception.HubAlreadyExistsException if a unique index
     *         (one owned hub per player and airport, one free hub per player) rejects it (backstop to the lock)
     */
    Hub save(Hub hub);
}
