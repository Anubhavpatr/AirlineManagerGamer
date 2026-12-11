package com.airlinemanager.wallet.application.port.in;

/**
 * Takes money from a player's wallet, or refuses if the balance is too low (answered with
 * {@code WalletDebitRejected}, not an error). Not reachable from the public API. Idempotent by
 * message id (inbox) and by request id: a repeated request id never debits twice and publishes the
 * first answer again, even if the balance has changed since.
 *
 * @throws com.airlinemanager.wallet.domain.exception.WalletNotFoundException if the player has no
 *         wallet yet (transient right after registration: retried)
 * @throws com.airlinemanager.domaincore.InvariantViolationException {@code wallet.request_id_reused}
 *         if the request id was used for a different request
 */
public interface DebitWalletUseCase {

    Outcome debit(DebitWalletCommand command);

    enum Outcome {
        DEBITED,
        /** Insufficient funds: nothing changed, {@code WalletDebitRejected} published. */
        REJECTED,
        /** This message id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** This request id was already answered: nothing changed, the same answer published again. */
        REPEATED_REQUEST
    }
}
