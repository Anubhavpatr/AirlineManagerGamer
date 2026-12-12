package com.airlinemanager.network.application.port.in;

/**
 * Cancels one route, hub purchase or audit with reason {@code network.payment_timeout} if it still
 * waits for payment after the payment timeout. Re-checks under the row lock, so concurrent runs are safe.
 */
public interface CancelOverduePaymentUseCase {

    /** @return {@code true} if it was cancelled */
    boolean cancelIfOverdue(OverduePayment payment);
}
