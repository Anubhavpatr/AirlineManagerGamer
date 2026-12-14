package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase.Step;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Creates the aircraft of paid multiple-aircraft orders, every {@code app.fleet.order-fulfilment-interval}
 * (default 15 s; round 11 brief F-b, ADR 0039).
 *
 * <p>Several replicas (ADR 0019): the job takes the lease {@value #LEASE} (2 × interval, at most 5 min),
 * claims {@code PAID} orders with {@code FOR UPDATE SKIP LOCKED} in short claim transactions of at most
 * {@value #BATCH} (keyset by order id), then creates one aircraft per mini transaction (the order locked again
 * with {@code SKIP LOCKED}, re-checked by the domain). At most {@value #MAX_AIRCRAFT} aircraft per run; the
 * next run continues. The lease is released in a {@code finally} block; correctness does not depend on it.
 * Scheduled by {@code SchedulingConfig} with a jittered initial delay.
 */
@Component
public class OrderFulfilmentJob implements Runnable {

    public static final String LEASE = "fleet.order-fulfilment";
    static final int BATCH = FulfilOrdersUseCase.MAX_BATCH;
    /** At most this many aircraft per run. */
    static final int MAX_AIRCRAFT = 40;

    private static final Logger log = LoggerFactory.getLogger(OrderFulfilmentJob.class);

    private final FulfilOrdersUseCase fulfilOrders;
    private final JobLeases leases;
    private final Duration interval;

    OrderFulfilmentJob(FulfilOrdersUseCase fulfilOrders, JobLeases leases,
                       @Value("${app.fleet.order-fulfilment-interval:PT15S}") Duration interval) {
        this.fulfilOrders = fulfilOrders;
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
            log.debug("Order fulfilment: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int created = fulfil();
            if (created > 0) {
                log.info("Order fulfilment: {} aircraft created", created);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private int fulfil() {
        int created = 0;
        AircraftOrderId after = null;
        while (created < MAX_AIRCRAFT) {
            List<AircraftOrderId> claimed;
            try {
                claimed = fulfilOrders.claimPaid(after, BATCH);
            } catch (RuntimeException e) {
                log.error("Could not claim paid aircraft orders; next run retries", e);
                return created;
            }
            for (AircraftOrderId orderId : claimed) {
                created += fulfilOrder(orderId, MAX_AIRCRAFT - created);
                if (created >= MAX_AIRCRAFT) {
                    return created;
                }
            }
            if (claimed.size() < BATCH) {
                return created;
            }
            after = claimed.get(claimed.size() - 1);
        }
        return created;
    }

    /** Creates up to {@code budget} aircraft of one order, one mini transaction each. */
    private int fulfilOrder(AircraftOrderId orderId, int budget) {
        int created = 0;
        while (created < budget) {
            Step step;
            try {
                step = fulfilOrders.fulfilNext(orderId);
            } catch (RuntimeException e) {
                log.error("Could not create the next aircraft of order {}; next run retries", orderId, e);
                return created;
            }
            if (step.createdAircraft()) {
                created++;
            }
            if (step != Step.CREATED) {
                return created;
            }
        }
        return created;
    }
}
