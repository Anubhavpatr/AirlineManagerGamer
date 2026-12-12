package com.airlinemanager.research.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.research.application.port.in.CompleteResearchUseCase;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.domain.model.PlayerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Completes running researches whose (real) time is up, every {@code app.research.completion-interval}
 * (ADR 0026, ADR 0019): lease {@value #LEASE}, claims of at most {@value #BATCH} players
 * ({@code FOR UPDATE SKIP LOCKED}, keyset by player id), one mini transaction per player with a domain
 * re-check, release in {@code finally}. Publishes {@code ResearchCompleted} through the outbox.
 */
@Component
public class CompletionJob implements Runnable {

    public static final String LEASE = "research.completion";
    static final int BATCH = CompleteResearchUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(CompletionJob.class);

    private final CompleteResearchUseCase completion;
    private final JobLeases leases;
    private final Duration interval;

    CompletionJob(CompleteResearchUseCase completion, JobLeases leases,
                  @Value("${app.research.completion-interval:PT15S}") Duration interval) {
        this.completion = completion;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Completion: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int completed = 0;
            PlayerId after = null;
            for (int i = 0; i < MAX_BATCHES; i++) {
                List<PlayerId> claimed;
                try {
                    claimed = completion.claimDue(after, BATCH);
                } catch (RuntimeException e) {
                    log.error("Completion: could not claim players; next run retries", e);
                    break;
                }
                for (PlayerId player : claimed) {
                    after = player;
                    try {
                        if (completion.completeNext(player) == JobRowOutcome.APPLIED) {
                            completed++;
                        }
                    } catch (RuntimeException e) {
                        log.error("Completion of player {} failed; next run retries", player, e);
                    }
                }
                if (claimed.size() < BATCH) {
                    break;
                }
            }
            if (completed > 0) {
                log.info("Completion: {} researches completed", completed);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }
}
