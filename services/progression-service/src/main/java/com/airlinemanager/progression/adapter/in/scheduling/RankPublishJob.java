package com.airlinemanager.progression.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.progression.application.port.in.PublishRanksUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Publishes {@code RankRecorded} for unpublished ranking entries, every {@code app.progression.rank-publish-interval}
 * (round 9 brief, A; ADR 0019). Takes the lease {@value #LEASE}, then batches of at most {@value #BATCH} entries
 * ({@code FOR UPDATE SKIP LOCKED}), one mini transaction per batch, at most {@value #MAX_BATCHES} per run;
 * {@code published} set in the same transaction as the outbox rows is the backstop.
 */
@Component
public class RankPublishJob implements Runnable {

    public static final String LEASE = "progression.rank-publish";
    static final int BATCH = PublishRanksUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(RankPublishJob.class);

    private final PublishRanksUseCase publish;
    private final JobLeases leases;
    private final Duration interval;

    RankPublishJob(PublishRanksUseCase publish, JobLeases leases,
                   @Value("${app.progression.rank-publish-interval:PT5S}") Duration interval) {
        this.publish = publish;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Rank publish: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            publishAll();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void publishAll() {
        int published = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int n;
            try {
                n = publish.publishBatch(BATCH);
            } catch (RuntimeException e) {
                log.error("Rank publish: batch failed; next run retries", e);
                break;
            }
            published += n;
            if (n < BATCH) {
                break;
            }
        }
        if (published > 0) {
            log.info("Rank publish: {} RankRecorded written", published);
        }
    }
}
