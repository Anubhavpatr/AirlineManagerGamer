package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;

/**
 * Expires one aircraft's pending money request with reason {@code fleet.payment_timeout} if it is
 * still overdue: a purchase is cancelled, a check dropped. Re-checks under the row lock.
 */
public interface ExpireOverduePaymentUseCase {

    /** @return {@code true} if a request expired */
    boolean expireIfOverdue(AircraftId aircraftId);
}
