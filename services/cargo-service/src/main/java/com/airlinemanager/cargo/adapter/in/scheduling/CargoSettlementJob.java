package com.airlinemanager.cargo.adapter.in.scheduling;

import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase.DayOutcome;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Settles each player's last complete cargo day, every {@code app.cargo.settlement-interval} (ADR 0044, ADR 0019).
 *
 * <p>Takes the lease {@value #LEASE}, then claims players with a due day in batches of at most {@value #BATCH}
 * ({@code FOR UPDATE SKIP LOCKED}, keyset by player id) and settles one day per claimed player, each in its own mini
 * transaction. The lease is released in {@code finally}. Correctness does not depend on the lease: each day re-locks
 * the cursor with {@code SKIP LOCKED}, the domain re-checks it, and the {@code cargo_day} primary key is the backstop.
 */
@Component
public class CargoSettlementJob implements Runnable {

    public static final String LEASE = "cargo.settlement";
    static final int BATCH = SettleCargoDaysUseCase.MAX_BATCH;
    /** At most this many claims per run (1000 players); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(CargoSettlementJob.class);

    private final SettleCargoDaysUseCase settle;
    private final JobLeases leases;
    private final Duration interval;

    CargoSettlementJob(SettleCargoDaysUseCase settle, JobLeases leases,
                       @Value("${app.cargo.settlement-interval:PT30S}") Duration interval) {
        this.settle = settle;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Cargo settlement: lease {} held by another replica, skipping this run", LEASE);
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
            log.error("Cargo settlement: could not read the game clock; next run retries", e);
            return;
        }
        if (lastComplete.isEmpty()) {
            log.debug("Cargo settlement: the game clock has not started");
            return;
        }
        PlayerId after = null;
        int settled = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<PlayerId> claimed;
            try {
                claimed = settle.claimDue(after, lastComplete.get(), BATCH);
            } catch (RuntimeException e) {
                log.error("Cargo settlement: could not claim players; next run retries", e);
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
            log.info("Cargo settlement: {} players settled for game day {}", settled, lastComplete.get());
        }
    }

    private int settlePlayer(PlayerId player, LocalDate lastComplete) {
        DayOutcome outcome;
        try {
            outcome = settle.settleNext(player, lastComplete);
        } catch (RuntimeException e) {
            log.error("Cargo settlement of player {} failed; next run retries", player, e);
            return 0;
        }
        if (outcome.kind() != DayOutcome.Kind.SETTLED) {
            log.debug("Cargo settlement: player {}: {}", player, outcome.kind());
            return 0;
        }
        if (outcome.skipped() > 0) {
            log.warn("Cargo settlement: player {}: {} game days before {} skipped (only the last one is settled)",
                    player, outcome.skipped(), outcome.day());
        }
        if (outcome.unknownRoutes() > 0) {
            log.warn("Cargo settlement: player {} day {}: {} flown routes are unknown and earn nothing", player,
                    outcome.day(), outcome.unknownRoutes());
        }
        log.debug("Cargo settlement: player {} day {} net {}", player, outcome.day(), outcome.net());
        return 1;
    }
}
