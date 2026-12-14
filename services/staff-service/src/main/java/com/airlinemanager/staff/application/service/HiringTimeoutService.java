package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.TimeOutHiringsUseCase;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Hirings the wallet has not answered in time, like banking's payment timeout (same 2 minutes): one short
 * transaction per batch of at most 25 workforces claimed {@code FOR UPDATE SKIP LOCKED} (oldest hiring first), the
 * domain re-checks each ({@code timeOutHiring}). Only workforce rows are locked.
 */
public class HiringTimeoutService implements TimeOutHiringsUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public HiringTimeoutService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, Clock clock,
                                Duration timeout) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional
    public Batch timeOutBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<Workforce> claimed = workforces.findWithOverdueHiringForUpdateSkipLocked(now.minus(timeout), limit);
        int handled = 0;
        for (Workforce workforce : claimed) {
            if (workforce.timeOutHiring(now, timeout)) {
                workforces.save(workforce);
                eventPublisher.publish(workforce.pullDomainEvents());
                handled++;
            }
        }
        return new Batch(claimed.size(), handled);
    }
}
