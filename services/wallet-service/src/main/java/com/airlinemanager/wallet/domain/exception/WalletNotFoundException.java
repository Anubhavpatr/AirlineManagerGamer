package com.airlinemanager.wallet.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.wallet.domain.model.PlayerId;

/**
 * No wallet exists (yet) for this player. Right after registration this is expected for a moment:
 * the wallet is opened asynchronously from {@code PlayerCreated}.
 */
public class WalletNotFoundException extends DomainException {

    public static final String CODE = "wallet.not_found";

    public WalletNotFoundException(PlayerId id) {
        super(CODE, "No wallet exists for player " + id);
    }
}
