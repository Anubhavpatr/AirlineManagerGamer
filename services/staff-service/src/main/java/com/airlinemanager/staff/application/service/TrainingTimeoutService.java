package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Trainings the wallet has not answered in time (round 12 brief T-c), the second claim of the
 * {@code staff.hiring-timeout} job with the same timeout as hirings: one short transaction per batch of at most 25
 * workforces claimed {@code FOR UPDATE SKIP LOCKED} (oldest training first), the domain re-checks each
 * ({@code timeOutTraining}). Only workforce rows are locked (their training rows are written under them).
 */
public class TrainingTimeoutService implements TimeOutTrainingsUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public TrainingTimeoutService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, Clock clock,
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
    public Batch timeOutTrainingBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<Workforce> claimed = workforces.findWithOverdueTrainingForUpdateSkipLocked(now.minus(timeout), limit);
        int handled = 0;
        for (Workforce workforce : claimed) {
            if (workforce.timeOutTraining(now, timeout)) {
                workforces.save(workforce);
                eventPublisher.publish(workforce.pullDomainEvents());
                handled++;
            }
        }
        return new Batch(claimed.size(), handled);
    }
}
