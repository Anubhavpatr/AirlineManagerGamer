package com.airlinemanager.wallet.application.port.out;

import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Wallet;

import java.util.Optional;

public interface WalletRepository {

    /** Plain read, no lock. For queries. */
    Optional<Wallet> findById(PlayerId playerId);

    /**
     * Loads the wallet with {@code PESSIMISTIC_WRITE} ({@code SELECT … FOR UPDATE}): the row stays
     * locked until the transaction ends, so concurrent credits and debits of one wallet queue
     * (ADR 0001). For use cases that change a wallet.
     */
    Optional<Wallet> findByIdForUpdate(PlayerId playerId);

    /**
     * Pessimistic lock for opening a wallet that has no row yet: blocks while another transaction
     * opens the same wallet. Call before checking {@link #exists(PlayerId)}.
     */
    void lockForOpening(PlayerId playerId);

    boolean exists(PlayerId playerId);

    Wallet save(Wallet wallet);
}
