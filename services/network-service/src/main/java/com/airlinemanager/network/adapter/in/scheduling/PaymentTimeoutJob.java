package com.airlinemanager.network.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.OverdueBatch;
import com.airlinemanager.network.application.port.in.OverduePayment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Cancels routes, hub purchases and audits whose payment got no answer within
 * {@code app.network.payment-timeout}, every {@code app.network.payment-timeout-check-interval}
 * (ADR 0008, ADR 0015, ADR 0019).
 *
 * <p>Several replicas: the job first takes the lease {@value #LEASE} (2 × interval, at most 5 min)
 * so only one replica scans at a time, then cancels in mini transactions of at most
 * {@value #BATCH} rows each, claimed with {@code FOR UPDATE SKIP LOCKED}; the lease is released in a
 * {@code finally} block. Correctness does not depend on the lease: rows are claimed, and the domain
 * checks each one again. Scheduled by {@code SchedulingConfig} with a jittered initial delay.
 */
@Component
public class PaymentTimeoutJob implements Runnable {

    public static final String LEASE = "network.payment-timeout";
    static final int BATCH = CancelOverduePaymentUseCase.MAX_BATCH;
    /** At most this many batches per kind and run (1000 rows); the next run continues. */
    static final int MAX_BATCHES_PER_KIND = 40;

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final CancelOverduePaymentUseCase cancelOverduePayment;
    private final JobLeases leases;
    private final Duration interval;

    PaymentTimeoutJob(CancelOverduePaymentUseCase cancelOverduePayment, JobLeases leases,
                      @Value("${app.network.payment-timeout-check-interval:PT30S}") Duration interval) {
        this.cancelOverduePayment = cancelOverduePayment;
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
            int cancelled = 0;
            for (OverduePayment.Kind kind : OverduePayment.Kind.values()) {
                cancelled += cancelOverdue(kind);
            }
            if (cancelled > 0) {
                log.info("Payment timeout: {} cancelled", cancelled);
            }
        } finally {
            release();
        }
    }

    private int cancelOverdue(OverduePayment.Kind kind) {
        int cancelled = 0;
        for (int i = 0; i < MAX_BATCHES_PER_KIND; i++) {
            OverdueBatch batch;
            try {
                batch = cancelOverduePayment.cancelOverdueBatch(kind, BATCH);
            } catch (RuntimeException e) {
                log.error("Could not cancel overdue {} payments; next run retries", kind, e);
                return cancelled;
            }
            if (batch.cancelled() > 0) {
                log.info("{} {} cancelled: no payment answer in time (network.payment_timeout)", batch.cancelled(),
                        kind.name().toLowerCase(java.util.Locale.ROOT));
            }
            cancelled += batch.cancelled();
            if (batch.claimed() < BATCH) {
                break;
            }
        }
        return cancelled;
    }

    private void release() {
        try {
            leases.release(LEASE);
        } catch (RuntimeException e) {
            log.warn("Could not release lease {}; it expires on its own", LEASE, e);
        }
    }
}
