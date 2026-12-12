package com.airlinemanager.operations.domain.model;

/**
 * <pre>
 * PENDING_PAYMENT ──► SETTLED   (credit or debit confirmed; or nothing to move)
 *        └──────────► UNPAID    (debit refused: the loss is carried into the next settled day)
 * </pre>
 */
public enum ResultStatus {
    PENDING_PAYMENT, SETTLED, UNPAID
}
