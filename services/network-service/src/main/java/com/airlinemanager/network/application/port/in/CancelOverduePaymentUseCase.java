package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.RouteId;

/**
 * Cancels one route with reason {@code network.payment_timeout} if it still waits for payment after
 * the payment timeout. Re-checks under the row lock, so concurrent runs are safe.
 */
public interface CancelOverduePaymentUseCase {

    /** @return {@code true} if the route was cancelled */
    boolean cancelIfOverdue(RouteId routeId);
}
