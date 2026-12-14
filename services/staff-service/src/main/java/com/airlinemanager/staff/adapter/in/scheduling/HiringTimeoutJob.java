package com.airlinemanager.staff.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.staff.application.port.in.TimeOutHiringsUseCase;
import com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Times out hirings whose debit got no wallet answer within {@code app.staff.payment-timeout}, every
 * {@code app.staff.payment-timeout-interval} (banking's payment timeout pattern and values; ADR 0019): lease
 * {@value #LEASE}, batches of at most {@value #BATCH} workforces claimed {@code FOR UPDATE SKIP LOCKED}, domain
 * re-check, release in {@code finally}. Round 12 (brief T-c, ADR 0019 row extended): a second claim under the same
 * lease, overdue trainings, also at most {@value #MAX_BATCHES} batches of at most {@value #BATCH} workforces
 * ({@code FOR UPDATE SKIP LOCKED}, domain re-check {@code timeOutTraining}).
 */
@Component
public class HiringTimeoutJob implements Runnable {

    public static final String LEASE = "staff.hiring-timeout";
    static final int BATCH = TimeOutHiringsUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(HiringTimeoutJob.class);

    private final TimeOutHiringsUseCase timeOut;
    private final TimeOutTrainingsUseCase timeOutTrainings;
    private final JobLeases leases;
    private final Duration interval;

    HiringTimeoutJob(TimeOutHiringsUseCase timeOut, TimeOutTrainingsUseCase timeOutTrainings, JobLeases leases,
                     @Value("${app.staff.payment-timeout-interval:PT15S}") Duration interval) {
        this.timeOut = timeOut;
        this.timeOutTrainings = timeOutTrainings;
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
            int trainings = timeOutTrainings();
            if (trainings > 0) {
                log.warn("Training timeout: {} trainings had no wallet answer in time", trainings);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    /** The second claim (round 12): overdue trainings, at most {@value #MAX_BATCHES} batches. */
    private int timeOutTrainings() {
        int handled = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            TimeOutTrainingsUseCase.Batch batch;
            try {
                batch = timeOutTrainings.timeOutTrainingBatch(BATCH);
            } catch (RuntimeException e) {
                log.error("Could not time out trainings; next run retries", e);
                break;
            }
            handled += batch.handled();
            if (batch.claimed() < BATCH) {
                break;
            }
        }
        return handled;
    }
}
