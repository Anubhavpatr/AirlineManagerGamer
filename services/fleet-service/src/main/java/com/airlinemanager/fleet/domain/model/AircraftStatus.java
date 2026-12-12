package com.airlinemanager.fleet.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► IN_DELIVERY ──► IN_SERVICE ──► SOLD
 *        └──────────► CANCELLED
 * </pre>
 */
public enum AircraftStatus {
    /** Ordered; waiting for the wallet's answer to the purchase debit. */
    PENDING_PAYMENT,
    /** Paid; travelling to the player until {@code deliveryDueAt} (real time, ADR 0020). */
    IN_DELIVERY,
    /** Delivered; can fly, be assigned, checked and sold. */
    IN_SERVICE,
    /** The purchase debit was refused or never answered. Final. */
    CANCELLED,
    /** Sold to the market (ADR 0020). Final; the row stays for history. */
    SOLD
}
