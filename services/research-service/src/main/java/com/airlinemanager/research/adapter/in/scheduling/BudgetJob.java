package com.airlinemanager.research.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.research.application.port.in.BudgetOutcome;
import com.airlinemanager.research.application.port.in.CreditDailyBudgetsUseCase;
import com.airlinemanager.research.domain.model.PlayerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Credits every player's daily R$ budget, every {@code app.research.budget.interval} (ADR 0026, ADR 0019).
 *
 * <p>Takes the lease {@value #LEASE} (2 × interval, at most 5 min), then claims due players in batches of
 * at most {@value #BATCH} ({@code FOR UPDATE SKIP LOCKED}, keyset by player id) and, per claimed player,
 * runs one mini transaction per game day (skip beyond the catch-up limit, then oldest day first) until
 * nothing is due. The lease is released in {@code finally}. Correctness does not depend on the lease:
 * each day re-locks the cursor with {@code SKIP LOCKED}, the domain re-checks, and the deterministic
 * request id makes the wallet pay a day once. No remote call: requests go to the outbox.
 */
@Component
public class BudgetJob implements Runnable {

    public static final String LEASE = "research.budget";
    static final int BATCH = CreditDailyBudgetsUseCase.MAX_BATCH;
    /** At most this many claims per run (1000 players); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(BudgetJob.class);

    private final CreditDailyBudgetsUseCase budgets;
    private final JobLeases leases;
    private final Duration interval;
    private final int maxStepsPerPlayer;

    BudgetJob(CreditDailyBudgetsUseCase budgets, JobLeases leases,
              @Value("${app.research.budget.interval:PT30S}") Duration interval,
              @Value("${app.research.budget.catch-up-days:7}") int catchUpDays) {
        this.budgets = budgets;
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
            log.debug("Budget: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            creditAll();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void creditAll() {
        Optional<LocalDate> today;
        try {
            today = budgets.currentGameDay();
        } catch (RuntimeException e) {
            log.error("Budget: could not read the game clock; next run retries", e);
            return;
        }
        if (today.isEmpty()) {
            log.debug("Budget: the game clock has not started");
            return;
        }
        PlayerId after = null;
        int credited = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<PlayerId> claimed;
            try {
                claimed = budgets.claimDue(after, today.get(), BATCH);
            } catch (RuntimeException e) {
                log.error("Budget: could not claim players; next run retries", e);
                break;
            }
            for (PlayerId player : claimed) {
                credited += creditPlayer(player, today.get());
                after = player;
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        if (credited > 0) {
            log.info("Budget: {} player-days credited up to game day {}", credited, today.get());
        }
    }

    private int creditPlayer(PlayerId player, LocalDate today) {
        int credited = 0;
        for (int step = 0; step < maxStepsPerPlayer; step++) {
            BudgetOutcome outcome;
            try {
                outcome = budgets.creditNext(player, today);
            } catch (RuntimeException e) {
                log.error("Budget of player {} failed; next run retries", player, e);
                return credited;
            }
            switch (outcome.kind()) {
                case SKIPPED -> log.warn("Budget: player {} was idle too long; game days {} to {} skipped "
                        + "(catch-up limit)", player, outcome.from(), outcome.to());
                case CREDITED -> {
                    credited++;
                    log.debug("Budget: player {} day {} credited {} R$", player, outcome.from(), outcome.amount());
                }
                case BUSY -> log.debug("Budget: player {} is busy elsewhere", player);
                case NOTHING_DUE -> { }
            }
            if (!outcome.progressed()) {
                break;
            }
        }
        return credited;
    }
}
