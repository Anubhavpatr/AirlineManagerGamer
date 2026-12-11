package com.airlinemanager.wallet.application.port.in;

/**
 * Adds money to a player's wallet. Not reachable from the public API: players must not mint money.
 * Idempotent by message id (inbox) and by request id: a repeated request id credits nothing and
 * publishes the first answer again.
 *
 * @throws com.airlinemanager.wallet.domain.exception.WalletNotFoundException if the player has no
 *         wallet yet (transient right after registration: retried)
 * @throws com.airlinemanager.domaincore.InvariantViolationException {@code wallet.balance_overflow},
 *         or {@code wallet.request_id_reused} if the request id was used for a different request
 */
public interface CreditWalletUseCase {

    Outcome credit(CreditWalletCommand command);

    enum Outcome {
        CREDITED,
        /** This message id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** This request id was already answered: nothing changed, the same answer published again. */
        REPEATED_REQUEST
    }
}
