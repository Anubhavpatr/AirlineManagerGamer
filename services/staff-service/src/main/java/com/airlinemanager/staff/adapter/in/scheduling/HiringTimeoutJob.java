package com.airlinemanager.staff.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.staff.application.port.in.TimeOutHiringsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Times out hirings whose debit got no wallet answer within {@code app.staff.payment-timeout}, every
 * {@code app.staff.payment-timeout-interval} (banking's payment timeout pattern and values; ADR 0019): lease
 * {@value #LEASE}, batches of at most {@value #BATCH} workforces claimed {@code FOR UPDATE SKIP LOCKED}, domain
 * re-check, release in {@code finally}.
 */
@Component
public class HiringTimeoutJob implements Runnable {

    public static final String LEASE = "staff.hiring-timeout";
    static final int BATCH = TimeOutHiringsUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(HiringTimeoutJob.class);

    private final TimeOutHiringsUseCase timeOut;
    private final JobLeases leases;
    private final Duration interval;

    HiringTimeoutJob(TimeOutHiringsUseCase timeOut, JobLeases leases,
                     @Value("${app.staff.payment-timeout-interval:PT15S}") Duration interval) {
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
            log.debug("Hiring timeout: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int handled = 0;
            for (int i = 0; i < MAX_BATCHES; i++) {
                TimeOutHiringsUseCase.Batch batch;
                try {
                    batch = timeOut.timeOutBatch(BATCH);
                } catch (RuntimeException e) {
                    log.error("Could not time out hirings; next run retries", e);
                    break;
                }
                handled += batch.handled();
                if (batch.claimed() < BATCH) {
                    break;
                }
            }
            if (handled > 0) {
                log.warn("Hiring timeout: {} hirings had no wallet answer in time", handled);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }
}
