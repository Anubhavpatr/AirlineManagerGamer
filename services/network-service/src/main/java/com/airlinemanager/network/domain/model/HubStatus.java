package com.airlinemanager.network.domain.model;

/**
 * <pre>
 * (free) ─────────────────► ACTIVE
 * PENDING_PAYMENT ────────► ACTIVE
 *        └────────────────► CANCELLED
 * </pre>
 */
public enum HubStatus {
    /** Bought; waiting for the wallet's answer to the debit request. */
    PENDING_PAYMENT,
    /** Owned. Routes may start here. A hub never leaves this state (no selling yet). */
    ACTIVE,
    /** The debit was refused or never answered. Final. */
    CANCELLED;

    /** Pending and active hubs count as owned: for the one-hub-per-airport rule and the hub price. */
    public boolean isOwned() {
        return this == PENDING_PAYMENT || this == ACTIVE;
    }
}
