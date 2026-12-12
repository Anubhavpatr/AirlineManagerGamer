package com.airlinemanager.operations.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.operations.application.port.in.DayOutcome;
import com.airlinemanager.operations.application.port.in.SettleGameDaysUseCase;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Settles every complete game day of every player, every {@code app.operations.settlement-interval}
 * (ADR 0017, ADR 0019).
 *
 * <p>Takes the lease {@value #LEASE} (2 × interval, at most 5 min), then claims due players in batches
 * of at most {@value #BATCH} ({@code FOR UPDATE SKIP LOCKED}, keyset by player id) and, per claimed
 * player, runs one mini transaction per game day (skip beyond the catch-up limit, then oldest day
 * first) until nothing is due. The lease is released in {@code finally}. Correctness does not depend
 * on the lease: each day re-locks the player's cursor with {@code SKIP LOCKED} and the domain re-checks
 * it; the unique {@code (player_id, game_day)} key is the backstop. Scheduled by {@code SchedulingConfig}
 * with a jittered initial delay.
 */
@Component
public class SettlementJob implements Runnable {

    public static final String LEASE = "operations.settlement";
    static final int BATCH = SettleGameDaysUseCase.MAX_BATCH;
    /** At most this many claims per run (1000 players); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(SettlementJob.class);

    private final SettleGameDaysUseCase settle;
    private final JobLeases leases;
    private final Duration interval;
    private final int maxStepsPerPlayer;

    SettlementJob(SettleGameDaysUseCase settle, JobLeases leases,
                  @Value("${app.operations.settlement-interval:PT30S}") Duration interval,
                  @Value("${app.operations.settlement-catch-up-days:7}") int catchUpDays) {
        this.settle = settle;
        this.leases = leases;
        this.interval = interval;
        this.maxStepsPerPlayer = catchUpDays + 1; // one skip, then the days kept
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Settlement: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            settleAll();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void settleAll() {
        Optional<LocalDate> lastComplete;
        try {
            lastComplete = settle.lastCompleteGameDay();
        } catch (RuntimeException e) {
            log.error("Settlement: could not read the game clock; next run retries", e);
            return;
        }
        if (lastComplete.isEmpty()) {
            log.debug("Settlement: the game clock has not started");
            return;
        }
        PlayerId after = null;
        int settled = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<PlayerId> claimed;
            try {
                claimed = settle.claimDue(after, lastComplete.get(), BATCH);
            } catch (RuntimeException e) {
                log.error("Settlement: could not claim players; next run retries", e);
                break;
            }
            for (PlayerId player : claimed) {
                settled += settlePlayer(player, lastComplete.get());
                after = player;
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        if (settled > 0) {
            log.info("Settlement: {} player-days settled up to game day {}", settled, lastComplete.get());
        }
    }

    private int settlePlayer(PlayerId player, LocalDate lastComplete) {
        int settled = 0;
        for (int step = 0; step < maxStepsPerPlayer; step++) {
            DayOutcome outcome;
            try {
                outcome = settle.settleNext(player, lastComplete);
            } catch (RuntimeException e) {
                log.error("Settlement of player {} failed; next run retries", player, e);
                return settled;
            }
            switch (outcome.kind()) {
                case SKIPPED -> log.warn("Settlement: player {} was idle too long; game days {} to {} skipped "
                        + "(catch-up limit)", player, outcome.from(), outcome.to());
                case SETTLED -> {
                    settled++;
                    if (!outcome.routesWithoutMarket().isEmpty()) {
                        log.warn("Settlement: player {} day {}: routes {} flew without a known market and were left out",
                                player, outcome.from(), outcome.routesWithoutMarket());
                    }
                    log.debug("Settlement: player {} day {} net {}", player, outcome.from(), outcome.netAmount());
                }
                case BUSY -> log.debug("Settlement: player {} is busy elsewhere", player);
                case NOTHING_DUE -> { }
            }
            if (!outcome.progressed()) {
                break;
            }
        }
        return settled;
    }
}
