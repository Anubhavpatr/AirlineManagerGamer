package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ChargeInstallmentsUseCase;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The installment job's mini transactions. Claim: due loan ids {@code FOR UPDATE SKIP LOCKED} (the claim
 * commits at once; it only spreads the work). Charge: the loan row again {@code FOR UPDATE SKIP LOCKED}
 * (held elsewhere = busy, next run), the domain re-checks it ({@code requestInstallment}), then the
 * installment row and its {@code wallet.DebitRequested} commit together. Only loan rows are locked; the
 * job never takes the player lock (lock order: player, then loan; nobody waits for a player lock while
 * holding a loan row).
 */
public class InstallmentService implements ChargeInstallmentsUseCase {

    private final LoanRepository loans;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public InstallmentService(LoanRepository loans, GameClockRepository clocks, DomainEventPublisher eventPublisher,
                              Clock clock) {
        this.loans = loans;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean clockStarted() {
        return clocks.current().isStarted();
    }

    @Override
    @Transactional
    public List<LoanId> claimDue(LoanId after, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return loans.claimDueSkipLocked(after, clocks.current().gameTimeAt(clock.instant()), limit);
    }

    @Override
    @Transactional
    public Outcome chargeNext(LoanId loanId) {
        Optional<Loan> claimed = loans.findByIdForUpdateSkipLocked(loanId);
        if (claimed.isEmpty()) {
            return Outcome.BUSY;
        }
        Loan loan = claimed.get();
        Instant now = clock.instant();
        if (!loan.requestInstallment(clocks.current().gameTimeAt(now), now)) {
            return Outcome.NOT_DUE;
        }
        loans.save(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return Outcome.CHARGED;
    }
}
