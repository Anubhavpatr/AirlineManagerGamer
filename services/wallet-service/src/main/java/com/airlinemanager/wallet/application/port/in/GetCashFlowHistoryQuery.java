package com.airlinemanager.wallet.application.port.in;

/** The player's own money movements, newest first, a page at a time (ADR 0025). Read-only. */
public interface GetCashFlowHistoryQuery {

    /** A player without a wallet (yet) has an empty history, not an error. */
    CashFlowHistoryPage history(CashFlowHistoryRequest request);
}
