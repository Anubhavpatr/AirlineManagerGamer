package com.airlinemanager.network.adapter.in.scheduling;

import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.network.application.port.in.OverduePayment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cancels routes, hub purchases and audits whose payment got no answer within
 * {@code app.network.payment-timeout}, every {@code app.network.payment-timeout-check-interval}.
 * Each in its own transaction; safe to run on several replicas at once (ADR 0008, ADR 0015).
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
        for (OverduePayment payment : overduePayments.overduePayments()) {
            try {
                if (cancelOverduePayment.cancelIfOverdue(payment)) {
                    cancelled++;
                    log.info("{} cancelled: no payment answer in time (network.payment_timeout)", payment);
                }
            } catch (RuntimeException e) {
                log.error("Could not cancel overdue {}; next run retries", payment, e);
            }
        }
        if (cancelled > 0) {
            log.info("Payment timeout: {} cancelled", cancelled);
        }
    }
}
