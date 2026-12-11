package com.airlinemanager.fleet.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► IN_SERVICE   (SOLD in 6b)
 *        └──────────► CANCELLED
 * </pre>
 */
public enum AircraftStatus {
    /** Ordered; waiting for the wallet's answer to the purchase debit. */
    PENDING_PAYMENT,
    /** Paid and delivered (delivery is instant in 6a). */
    IN_SERVICE,
    /** The purchase debit was refused or never answered. Final. */
    CANCELLED
}
