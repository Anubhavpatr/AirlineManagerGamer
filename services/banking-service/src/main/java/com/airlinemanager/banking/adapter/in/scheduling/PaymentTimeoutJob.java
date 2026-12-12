package com.airlinemanager.banking.adapter.in.scheduling;

import com.airlinemanager.banking.application.port.in.TimeOutPaymentsUseCase;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Handles loans whose wallet request got no answer within {@code app.banking.payment-timeout}, every
 * {@code app.banking.payment-timeout-interval} (ADR 0027, ADR 0019; the same pattern as the operations
 * study timeout): lease {@value #LEASE}, batches of at most {@value #BATCH} claimed
 * {@code FOR UPDATE SKIP LOCKED}, domain re-check, release in {@code finally}.
 */
@Component
public class PaymentTimeoutJob implements Runnable {

    public static final String LEASE = "banking.payment-timeout";
    static final int BATCH = TimeOutPaymentsUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final TimeOutPaymentsUseCase timeOut;
    private final JobLeases leases;
    private final Duration interval;

    PaymentTimeoutJob(TimeOutPaymentsUseCase timeOut, JobLeases leases,
                      @Value("${app.banking.payment-timeout-interval:PT15S}") Duration interval) {
        this.timeOut = timeOut;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Payment timeout: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int handled = 0;
            for (int i = 0; i < MAX_BATCHES; i++) {
                TimeOutPaymentsUseCase.Batch batch;
                try {
                    batch = timeOut.timeOutBatch(BATCH);
                } catch (RuntimeException e) {
                    log.error("Could not handle overdue loan payments; next run retries", e);
                    break;
                }
                handled += batch.handled();
                if (batch.claimed() < BATCH) {
                    break;
                }
            }
            if (handled > 0) {
                log.warn("Payment timeout: {} loan requests had no wallet answer in time (re-sent or timed out)",
                        handled);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }
}
