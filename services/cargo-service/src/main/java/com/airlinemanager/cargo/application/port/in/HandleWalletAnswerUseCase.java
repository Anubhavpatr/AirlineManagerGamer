package com.airlinemanager.cargo.application.port.in;

/** Ends a cargo day that waits for the wallet. */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    /** {@code UNKNOWN_REQUEST}: not a cargo day's request id. */
    enum Outcome { SETTLED, UNPAID, NO_CHANGE, UNKNOWN_REQUEST, DUPLICATE_EVENT }
}
