package com.airlinemanager.network.adapter.in.scheduling;

import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.network.domain.model.RouteId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cancels routes whose payment got no answer within {@code app.network.payment-timeout}, every
 * {@code app.network.payment-timeout-check-interval}. Each route in its own transaction; safe to
 * run on several replicas at once (ADR 0008).
 */
@Component
public class PaymentTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final ListOverduePaymentsQuery overduePayments;
    private final CancelOverduePaymentUseCase cancelOverduePayment;

    PaymentTimeoutJob(ListOverduePaymentsQuery overduePayments, CancelOverduePaymentUseCase cancelOverduePayment) {
        this.overduePayments = overduePayments;
        this.cancelOverduePayment = cancelOverduePayment;
    }

    @Scheduled(initialDelayString = "${app.network.payment-timeout-check-interval:PT30S}",
            fixedDelayString = "${app.network.payment-timeout-check-interval:PT30S}")
    public void run() {
        int cancelled = 0;
        for (RouteId routeId : overduePayments.overduePayments()) {
            try {
                if (cancelOverduePayment.cancelIfOverdue(routeId)) {
                    cancelled++;
                    log.info("Route {} cancelled: no payment answer in time (network.payment_timeout)", routeId);
                }
            } catch (RuntimeException e) {
                log.error("Could not cancel overdue route {}; next run retries", routeId, e);
            }
        }
        if (cancelled > 0) {
            log.info("Payment timeout: {} route(s) cancelled", cancelled);
        }
    }
}
