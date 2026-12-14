package com.airlinemanager.staff.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.staff.application.port.in.PayPayrollUseCase;
import com.airlinemanager.staff.application.port.in.PayPayrollUseCase.DayOutcome;
import com.airlinemanager.staff.domain.model.PlayerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Pays each player's complete game days, every {@code app.staff.payroll-interval} (round 10 brief, A; ADR 0019).
 *
 * <p>Takes the lease {@value #LEASE}, then claims players behind the last complete game day in batches of at most
 * {@value #BATCH} ({@code FOR UPDATE SKIP LOCKED}, keyset by player id) and pays one day per claimed player, each in
 * its own mini transaction (the next run pays the next day; at most one older day is caught up, older days are
 * skipped and logged). The lease is released in {@code finally}. Correctness does not depend on the lease: each day
 * re-locks the cursor with {@code SKIP LOCKED}, the domain re-checks it, and the {@code payroll_day} primary key is
 * the backstop.
 */
@Component
public class PayrollJob implements Runnable {

    public static final String LEASE = "staff.payroll";
    static final int BATCH = PayPayrollUseCase.MAX_BATCH;
    /** At most this many claims per run (1000 players); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(PayrollJob.class);

    private final PayPayrollUseCase pay;
    private final JobLeases leases;
    private final Duration interval;

    PayrollJob(PayPayrollUseCase pay, JobLeases leases,
               @Value("${app.staff.payroll-interval:PT30S}") Duration interval) {
        this.pay = pay;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Payroll: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            payAll();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void payAll() {
        Optional<LocalDate> lastComplete;
        try {
            lastComplete = pay.lastCompleteGameDay();
        } catch (RuntimeException e) {
            log.error("Payroll: could not read the game clock; next run retries", e);
            return;
        }
        if (lastComplete.isEmpty()) {
            log.debug("Payroll: the game clock has not started");
            return;
        }
        PlayerId after = null;
        int paid = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<PlayerId> claimed;
            try {
                claimed = pay.claimDue(after, lastComplete.get(), BATCH);
            } catch (RuntimeException e) {
                log.error("Payroll: could not claim players; next run retries", e);
                break;
            }
            for (PlayerId player : claimed) {
                paid += payPlayer(player, lastComplete.get());
                after = player;
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        if (paid > 0) {
            log.info("Payroll: {} player-days requested up to game day {}", paid, lastComplete.get());
        }
    }

    private int payPlayer(PlayerId player, LocalDate lastComplete) {
        DayOutcome outcome;
        try {
            outcome = pay.payNext(player, lastComplete);
        } catch (RuntimeException e) {
            log.error("Payroll of player {} failed; next run retries", player, e);
            return 0;
        }
        if (outcome.skipped() > 0) {
            log.warn("Payroll: player {}: {} game days before {} skipped (at most one day is caught up)", player,
                    outcome.skipped(), outcome.day());
        }
        return switch (outcome.kind()) {
            case PAID -> {
                log.debug("Payroll: player {} day {} amount {}", player, outcome.day(), outcome.amount());
                yield 1;
            }
            case ZERO -> 0;
            case BUSY -> {
                log.debug("Payroll: player {} is busy elsewhere", player);
                yield 0;
            }
            case NOTHING_DUE -> 0;
        };
    }
}
