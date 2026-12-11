package com.airlinemanager.wallet.application.port.out;

import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.model.RequestId;

import java.util.Optional;

/**
 * The answer given to every credit and debit request, by request id. Makes requests idempotent
 * beyond the inbox: an asker that retries with a new message but the same request id gets the
 * same answer. Must take part in the caller's transaction.
 */
public interface WalletRequestLog {

    Optional<WalletRequestEvent> find(RequestId requestId);

    /** Records the answer. Call in the transaction that changes the wallet, while it is locked. */
    void record(WalletRequestEvent answer);
}
