package com.airlinemanager.network.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► ACTIVE ──► CLOSED
 *        └──────────► CANCELLED
 * </pre>
 */
public enum RouteStatus {
    /** Requested; waiting for the wallet's answer to the debit request. */
    PENDING_PAYMENT,
    /** Paid and operating. Shown on the globe. */
    ACTIVE,
    /** The debit was refused or never answered. Final. */
    CANCELLED,
    /** Closed by the player. Final. No refund in 5b. */
    CLOSED;

    /** Pending and active routes count for the one-route-per-pair rule. */
    public boolean blocksPair() {
        return this == PENDING_PAYMENT || this == ACTIVE;
    }

    /**
     * Routes that count as "opened at the hub" for its discount (ADR 0015): a closed route still
     * counts (closing never restores the discount); a route cancelled for payment does not.
     */
    public boolean countsTowardsHubDiscount() {
        return this != CANCELLED;
    }
}
