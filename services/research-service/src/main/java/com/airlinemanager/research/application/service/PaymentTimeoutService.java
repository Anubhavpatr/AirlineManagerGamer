package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.CancelOverduePaymentsUseCase;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Gives up on R$ debits with no wallet answer after {@code payment-timeout} (job
 * {@code research.payment-timeout}): a research goes back to AVAILABLE, a Lab conversion is CANCELLED;
 * a debit that arrives later is refunded by the wallet answer handler. Claims are short transactions
 * ({@code SKIP LOCKED}, ≤ 25); each row is then one mini transaction that locks only that row
 * ({@code FOR UPDATE SKIP LOCKED}) and re-checks in the domain.
 */
public class PaymentTimeoutService implements CancelOverduePaymentsUseCase {

    private final PlayerResearchRepository researches;
    private final LabConversionRepository conversions;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(PlayerResearchRepository researches, LabConversionRepository conversions,
                                 DomainEventPublisher eventPublisher, Clock clock, Duration timeout) {
        this.researches = researches;
        this.conversions = conversions;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional
    public List<PlayerId> claimOverdueResearch(PlayerId after, int limit) {
        requireLimit(limit);
        return researches.claimPaymentOverdueSkipLocked(after, clock.instant().minus(timeout), limit);
    }

    @Override
    @Transactional
    public JobRowOutcome cancelOverdueResearch(PlayerId playerId) {
        Optional<PlayerResearch> locked = researches.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return JobRowOutcome.BUSY;
        }
        PlayerResearch research = locked.get();
        if (!research.cancelOverduePayment(clock.instant(), timeout)) {
            return JobRowOutcome.NOTHING_DUE;
        }
        researches.save(research);
        eventPublisher.publish(research.pullDomainEvents());
        return JobRowOutcome.APPLIED;
    }

    @Override
    @Transactional
    public List<ConversionId> claimOverdueConversions(ConversionId after, int limit) {
        requireLimit(limit);
        return conversions.claimOverdueSkipLocked(after, clock.instant().minus(timeout), limit);
    }

    @Override
    @Transactional
    public JobRowOutcome cancelOverdueConversion(ConversionId conversionId) {
        Optional<LabConversion> locked = conversions.findForUpdateSkipLocked(conversionId);
        if (locked.isEmpty()) {
            return JobRowOutcome.BUSY;
        }
        LabConversion conversion = locked.get();
        Instant now = clock.instant();
        if (!conversion.cancelIfPaymentOverdue(now, timeout)) {
            return JobRowOutcome.NOTHING_DUE;
        }
        conversions.save(conversion);
        eventPublisher.publish(conversion.pullDomainEvents());
        return JobRowOutcome.APPLIED;
    }

    private static void requireLimit(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
    }
}
