package com.airlinemanager.player.application.port.out;

import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;

import java.util.Optional;

public interface PlayerRepository {

    /** Plain read, no lock. For queries. */
    Optional<Player> findById(PlayerId id);

    /**
     * Loads the player with a pessimistic write lock held until the transaction ends (ADR 0001).
     * Use it in every use case that changes a player.
     */
    Optional<Player> findByIdForUpdate(PlayerId id);

    /**
     * Pessimistic lock for creating a player that has no row yet: blocks while another transaction
     * creates the same player. Call before checking {@link #exists(PlayerId)}.
     */
    void lockForCreation(PlayerId id);

    boolean exists(PlayerId id);

    Player save(Player player);
}
