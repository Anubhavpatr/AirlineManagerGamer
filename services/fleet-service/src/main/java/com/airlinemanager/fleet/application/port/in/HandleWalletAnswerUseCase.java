package com.airlinemanager.fleet.application.port.in;

/**
 * Reaction to the wallet's answer to one of an aircraft's money requests. Idempotent by message id
 * (inbox) and by the request's state: a repeated answer changes nothing.
 */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    enum Outcome {
        /** Purchase paid: the aircraft is in delivery (ADR 0020). */
        DELIVERY_SCHEDULED,
        ORDER_CANCELLED,
        CHECK_COMPLETED,
        CHECK_REJECTED,
        /** A multiple-aircraft order was paid: the fulfilment job creates its aircraft (ADR 0039). */
        ORDER_PAID,
        /** A multiple-aircraft order's debit was refused. */
        ORDER_REJECTED,
        /** Paid after the request (or order) expired: a refund was requested from the wallet. */
        REFUND_REQUESTED,
        /** A repeat, or an answer that no longer matters. */
        NO_CHANGE,
        /** This message id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** No aircraft or order of this player made this request (another asker's request): ignored. */
        UNKNOWN_REQUEST
    }
}
