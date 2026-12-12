package com.airlinemanager.operations.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.operations.application.port.in.CancelOverdueStudiesUseCase;
import com.airlinemanager.operations.application.port.in.OverdueBatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Cancels studies whose fee got no answer within {@code app.operations.studies.payment-timeout}, every
 * {@code app.operations.study-timeout-interval} (ADR 0017, ADR 0019): lease {@value #LEASE}, batches of
 * at most {@value #BATCH} claimed {@code FOR UPDATE SKIP LOCKED}, domain re-check, release in {@code finally}.
 */
@Component
public class StudyTimeoutJob implements Runnable {

    public static final String LEASE = "operations.study-timeout";
    static final int BATCH = CancelOverdueStudiesUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(StudyTimeoutJob.class);

    private final CancelOverdueStudiesUseCase cancelOverdue;
    private final JobLeases leases;
    private final Duration interval;

    StudyTimeoutJob(CancelOverdueStudiesUseCase cancelOverdue, JobLeases leases,
                    @Value("${app.operations.study-timeout-interval:PT15S}") Duration interval) {
        this.cancelOverdue = cancelOverdue;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Study timeout: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int cancelled = 0;
            for (int i = 0; i < MAX_BATCHES; i++) {
                OverdueBatch batch;
                try {
                    batch = cancelOverdue.cancelOverdueBatch(BATCH);
                } catch (RuntimeException e) {
                    log.error("Could not cancel overdue studies; next run retries", e);
                    break;
                }
                cancelled += batch.cancelled();
                if (batch.claimed() < BATCH) {
                    break;
                }
            }
            if (cancelled > 0) {
                log.info("Study timeout: {} studies cancelled (operations.payment_timeout)", cancelled);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }
}
