package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.CancelOverdueStudiesUseCase;
import com.airlinemanager.operations.application.port.in.OverdueBatch;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.domain.model.MarketStudy;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Cancels studies whose fee got no answer in time. One short transaction per batch of at most 25 rows,
 * claimed {@code FOR UPDATE SKIP LOCKED}; the domain re-checks each row ({@code cancelIfPaymentOverdue}).
 * Only {@code market_study} rows are locked, in {@code requested_at, study_id} order.
 */
public class StudyTimeoutService implements CancelOverdueStudiesUseCase {

    private final MarketStudyRepository studies;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public StudyTimeoutService(MarketStudyRepository studies, DomainEventPublisher eventPublisher, Clock clock,
                               Duration timeout) {
        this.studies = studies;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional
    public OverdueBatch cancelOverdueBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<MarketStudy> claimed = studies.findOverdueForUpdateSkipLocked(now.minus(timeout), limit);
        int cancelled = 0;
        for (MarketStudy study : claimed) {
            if (study.cancelIfPaymentOverdue(now, timeout)) {
                studies.save(study);
                eventPublisher.publish(study.pullDomainEvents());
                cancelled++;
            }
        }
        return new OverdueBatch(claimed.size(), cancelled);
    }
}
