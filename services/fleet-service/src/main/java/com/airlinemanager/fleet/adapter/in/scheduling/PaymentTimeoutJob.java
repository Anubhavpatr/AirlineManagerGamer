package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase;
import com.airlinemanager.fleet.application.port.in.OverdueBatch;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Expires aircraft money requests that got no answer within {@code app.fleet.payment-timeout}, every
 * {@code app.fleet.payment-timeout-check-interval}: an unpaid purchase is cancelled, an unpaid check
 * dropped (ADR 0011). Then, as a second claim, multiple-aircraft orders whose debit got no answer in the same
 * time are timed out (ADR 0039): the same rules, at most {@value #MAX_BATCHES} batches of {@value #BATCH}.
 *
 * <p>Several replicas (ADR 0019): the job first takes the lease {@value #LEASE} (2 × interval, at most
 * 5 min), then expires in mini transactions of at most {@value #BATCH} aircraft each, claimed with
 * {@code FOR UPDATE SKIP LOCKED}, and releases the lease in a {@code finally} block. Correctness does
 * not depend on the lease. Scheduled by {@code SchedulingConfig} with a jittered initial delay.
 */
@Component
public class PaymentTimeoutJob implements Runnable {

    public static final String LEASE = "fleet.payment-timeout";
    static final int BATCH = ExpireOverduePaymentUseCase.MAX_BATCH;
    /** At most this many batches per run (1000 aircraft); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final ExpireOverduePaymentUseCase expireOverduePayment;
    private final JobLeases leases;
    private final Duration interval;

    PaymentTimeoutJob(ExpireOverduePaymentUseCase expireOverduePayment, JobLeases leases,
                      @Value("${app.fleet.payment-timeout-check-interval:PT30S}") Duration interval) {
        this.expireOverduePayment = expireOverduePayment;
        this.leases = leases;
        this.interval = interval;
    }

    /** How often the job runs (fixed delay). */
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
            int expired = drain(() -> expireOverduePayment.expireOverdueBatch(BATCH), "money requests");
            if (expired > 0) {
                log.info("Payment timeout: {} request(s) expired (fleet.payment_timeout)", expired);
            }
            int timedOut = drain(() -> expireOverduePayment.expireOverdueOrderBatch(BATCH), "aircraft orders");
            if (timedOut > 0) {
                log.info("Payment timeout: {} aircraft order(s) timed out (fleet.payment_timeout)", timedOut);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    /** Up to {@value #MAX_BATCHES} batches, until one comes back short; a failed batch ends this claim's run. */
    private static int drain(java.util.function.Supplier<OverdueBatch> batches, String what) {
        int expired = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            OverdueBatch batch;
            try {
                batch = batches.get();
            } catch (RuntimeException e) {
                log.error("Could not expire overdue {}; next run retries", what, e);
                break;
            }
            expired += batch.expired();
            if (batch.claimed() < BATCH) {
                break;
            }
        }
        return expired;
    }
}
