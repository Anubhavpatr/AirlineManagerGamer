package com.airlinemanager.network.application.port.in;

/**
 * Reaction to the wallet's answer to a debit request of a route, a hub or an audit (found by request
 * id). Idempotent by message id (inbox) and by the aggregate's state: a repeated answer changes nothing.
 */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    enum Outcome {
        /** The route or hub is now ACTIVE, or the audit COMPLETED. */
        OPENED,
        /** The route, hub purchase or audit is now CANCELLED. */
        CANCELLED,
        /** Paid after it was cancelled: a refund was requested from the wallet. */
        REFUND_REQUESTED,
        /** A repeat, or an answer that no longer matters. */
        NO_CHANGE,
        /** This message id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** No route, hub or audit of this player has this request id (another asker's request): ignored. */
        UNKNOWN_REQUEST
    }
}
