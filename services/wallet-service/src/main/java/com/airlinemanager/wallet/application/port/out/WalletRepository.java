package com.airlinemanager.wallet.application.port.out;

import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Wallet;

import java.util.Optional;

public interface WalletRepository {

    /** Plain read, no lock. For queries. Use cases that change a wallet add a findByIdForUpdate (ADR 0001). */
    Optional<Wallet> findById(PlayerId playerId);

    /**
     * Pessimistic lock for opening a wallet that has no row yet: blocks while another transaction
     * opens the same wallet. Call before checking {@link #exists(PlayerId)}.
     */
    void lockForOpening(PlayerId playerId);

    boolean exists(PlayerId playerId);

    Wallet save(Wallet wallet);
}
