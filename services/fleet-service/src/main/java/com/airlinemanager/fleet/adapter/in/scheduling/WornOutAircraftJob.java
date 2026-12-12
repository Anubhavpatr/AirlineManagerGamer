package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.ListAssignedAircraftQuery;
import com.airlinemanager.fleet.application.port.in.UnassignWornOutAircraftUseCase;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Takes worn-out aircraft (wear at the take-off limit) off their routes, reason {@code worn_out},
 * every {@code app.fleet.worn-out-check-interval} (ADR 0011).
 *
 * <p>Several replicas (ADR 0019): the job takes the lease {@value #LEASE} first, pages through
 * assigned aircraft by id (plain read), and checks each aircraft in its own transaction that locks it
 * with {@code FOR UPDATE SKIP LOCKED} (held elsewhere = skipped, checked next run). The lease is
 * released in a {@code finally} block. Scheduled by {@code SchedulingConfig} with a jittered initial
 * delay.
 */
@Component
public class WornOutAircraftJob implements Runnable {

    public static final String LEASE = "fleet.worn-out";
    static final int PAGE = 200;

    private static final Logger log = LoggerFactory.getLogger(WornOutAircraftJob.class);

    private final ListAssignedAircraftQuery assignedAircraft;
    private final UnassignWornOutAircraftUseCase unassignWornOut;
    private final JobLeases leases;
    private final Duration interval;

    WornOutAircraftJob(ListAssignedAircraftQuery assignedAircraft, UnassignWornOutAircraftUseCase unassignWornOut,
                       JobLeases leases, @Value("${app.fleet.worn-out-check-interval:PT1M}") Duration interval) {
        this.assignedAircraft = assignedAircraft;
        this.unassignWornOut = unassignWornOut;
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
            log.debug("Worn-out check: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            check();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void check() {
        int unassigned = 0;
        AircraftId after = null;
        List<AircraftId> page;
        do {
            try {
                page = assignedAircraft.assignedAircraft(after, PAGE);
            } catch (RuntimeException e) {
                log.error("Could not list assigned aircraft; next run retries", e);
                return;
            }
            for (AircraftId id : page) {
                try {
                    if (unassignWornOut.unassignIfWornOut(id)) {
                        unassigned++;
                        log.info("Aircraft {} worn out: unassigned (worn_out)", id);
                    }
                } catch (RuntimeException e) {
                    log.error("Could not check aircraft {} for wear; next run retries", id, e);
                }
            }
            after = page.isEmpty() ? after : page.get(page.size() - 1);
        } while (page.size() == PAGE);
        if (unassigned > 0) {
            log.info("Worn-out check: {} aircraft unassigned", unassigned);
        }
    }
}
