package com.airlinemanager.progression.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.progression.application.port.in.BuildRankingUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Builds the ranking snapshot of the game day that ended, every {@code app.progression.ranking-interval}
 * (round 9 brief, A; ADR 0019). Takes the lease {@value #LEASE}, then at most {@value #MAX_BUILDS} mini
 * transactions (the due day and at most one day caught up), each claiming the cursor row with
 * {@code FOR UPDATE SKIP LOCKED}; the snapshot's primary key {@code game_day} is the backstop. Releases the lease
 * in {@code finally}; a failure is logged and the next run retries.
 */
@Component
public class RankingJob implements Runnable {

    public static final String LEASE = "progression.ranking";
    static final int MAX_BUILDS = 2;

    private static final Logger log = LoggerFactory.getLogger(RankingJob.class);

    private final BuildRankingUseCase build;
    private final JobLeases leases;
    private final Duration interval;

    RankingJob(BuildRankingUseCase build, JobLeases leases,
               @Value("${app.progression.ranking-interval:PT30S}") Duration interval) {
        this.build = build;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Ranking: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            buildDue();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void buildDue() {
        try {
            if (!build.clockStarted()) {
                log.debug("Ranking: the game clock has not started");
                return;
            }
            for (int i = 0; i < MAX_BUILDS; i++) {
                var built = build.buildNext();
                if (built.isEmpty()) {
                    return;
                }
                BuildRankingUseCase.Built b = built.get();
                if (b.skipped() > 0) {
                    log.warn("Ranking: {} game days before {} skipped (at most one day is caught up)", b.skipped(),
                            b.gameDay());
                }
                if (b.players() != null) {
                    log.info("Ranking: snapshot of {} built with {} players", b.gameDay(), b.players());
                }
            }
        } catch (RuntimeException e) {
            log.error("Ranking: build failed; next run retries", e);
        }
    }
}
