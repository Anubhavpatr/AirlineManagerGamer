package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase;
import com.airlinemanager.fleet.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.fleet.domain.model.AircraftId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Expires aircraft money requests that got no answer within {@code app.fleet.payment-timeout}, every
 * {@code app.fleet.payment-timeout-check-interval}: an unpaid purchase is cancelled, an unpaid check
 * dropped. Each aircraft in its own transaction; safe on several replicas at once.
 */
@Component
public class PaymentTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final ListOverduePaymentsQuery overduePayments;
    private final ExpireOverduePaymentUseCase expireOverduePayment;

    PaymentTimeoutJob(ListOverduePaymentsQuery overduePayments, ExpireOverduePaymentUseCase expireOverduePayment) {
        this.overduePayments = overduePayments;
        this.expireOverduePayment = expireOverduePayment;
    }

    @Scheduled(initialDelayString = "${app.fleet.payment-timeout-check-interval:PT30S}",
            fixedDelayString = "${app.fleet.payment-timeout-check-interval:PT30S}")
    public void run() {
        int expired = 0;
        for (AircraftId aircraftId : overduePayments.overduePayments()) {
            try {
                if (expireOverduePayment.expireIfOverdue(aircraftId)) {
                    expired++;
                    log.info("Aircraft {}: money request expired (fleet.payment_timeout)", aircraftId);
                }
            } catch (RuntimeException e) {
                log.error("Could not expire the money request of aircraft {}; next run retries", aircraftId, e);
            }
        }
        if (expired > 0) {
            log.info("Payment timeout: {} request(s) expired", expired);
        }
    }
}
