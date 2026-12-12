package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.TimeOutPaymentsUseCase;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanRules;
import com.airlinemanager.banking.domain.model.TimeoutOutcome;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Handles requests the wallet has not answered in time, like the operations study timeout: one short
 * transaction per batch of at most 25 loans claimed {@code FOR UPDATE SKIP LOCKED} (oldest request
 * first), the domain re-checks each ({@code timeOutPayment}). Only loan rows are locked.
 */
public class PaymentTimeoutService implements TimeOutPaymentsUseCase {

    private final LoanRepository loans;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(LoanRepository loans, GameClockRepository clocks, DomainEventPublisher eventPublisher,
                                 Clock clock, Duration timeout) {
        this.loans = loans;
        this.clocks = clocks;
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
        Instant gameNow = clocks.current().gameTimeAt(now);
        List<Loan> claimed = loans.findPaymentOverdueForUpdateSkipLocked(now.minus(timeout),
                LoanRules.MAX_DISBURSEMENT_RESENDS, limit);
        int handled = 0;
        for (Loan loan : claimed) {
            if (loan.timeOutPayment(now, timeout, gameNow) != TimeoutOutcome.NONE) {
                loans.save(loan);
                eventPublisher.publish(loan.pullDomainEvents());
                handled++;
            }
        }
        return new Batch(claimed.size(), handled);
    }
}
