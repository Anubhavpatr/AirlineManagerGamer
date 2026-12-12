package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.DeliverAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.DeliveryBatch;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Delivers paid aircraft whose delivery is due, every {@code app.fleet.delivery-check-interval}
 * (default 15 s): {@code IN_DELIVERY} → {@code IN_SERVICE} with {@code fleet.AircraftDelivered}
 * (ADR 0020). Delivery runs in real time, also in a fast game world.
 *
 * <p>Several replicas (ADR 0019): the job first takes the lease {@value #LEASE} (2 × interval, at most
 * 5 min), then delivers in mini transactions of at most {@value #BATCH} aircraft each, claimed with
 * {@code FOR UPDATE SKIP LOCKED} and re-checked by the domain, and releases the lease in a
 * {@code finally} block. Correctness does not depend on the lease. Scheduled by
 * {@code SchedulingConfig} with a jittered initial delay.
 */
@Component
public class DeliveryJob implements Runnable {

    public static final String LEASE = "fleet.delivery";
    static final int BATCH = DeliverAircraftUseCase.MAX_BATCH;
    /** At most this many batches per run (1000 aircraft); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(DeliveryJob.class);

    private final DeliverAircraftUseCase deliverAircraft;
    private final JobLeases leases;
    private final Duration interval;

    DeliveryJob(DeliverAircraftUseCase deliverAircraft, JobLeases leases,
                @Value("${app.fleet.delivery-check-interval:PT15S}") Duration interval) {
        this.deliverAircraft = deliverAircraft;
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
            log.debug("Delivery: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int delivered = 0;
            for (int i = 0; i < MAX_BATCHES; i++) {
                DeliveryBatch batch;
                try {
                    batch = deliverAircraft.deliverDueBatch(BATCH);
                } catch (RuntimeException e) {
                    log.error("Could not deliver due aircraft; next run retries", e);
                    break;
                }
                delivered += batch.delivered();
                if (batch.claimed() < BATCH) {
                    break;
                }
            }
            if (delivered > 0) {
                log.info("Delivery: {} aircraft delivered", delivered);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }
}
