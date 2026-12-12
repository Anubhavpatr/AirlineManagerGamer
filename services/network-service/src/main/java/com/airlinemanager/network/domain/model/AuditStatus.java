package com.airlinemanager.network.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► COMPLETED
 *        └──────────► CANCELLED
 * </pre>
 */
public enum AuditStatus {
    /** Requested; waiting for the wallet's answer to the fee. */
    PENDING_PAYMENT,
    /** Paid; the result is available. Final. */
    COMPLETED,
    /** The fee was refused or never answered. Final. */
    CANCELLED
}
