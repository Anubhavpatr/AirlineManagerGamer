package com.airlinemanager.operations.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► COMPLETED
 *        └──────────► CANCELLED (fee refused, or no answer within the payment timeout)
 * </pre>
 */
public enum StudyStatus {
    PENDING_PAYMENT, COMPLETED, CANCELLED
}
