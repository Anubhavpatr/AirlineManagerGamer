package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Shortens a loan. Lock order: player, then the loan row. Publishes {@code banking.LoanTermsChanged}
 * ({@code SHORTEN}) through the outbox when the weekly payment changes (round 9 brief, B2).
 */
public class ShortenLoanService implements ShortenLoanUseCase {

    private final LoanRepository loans;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public ShortenLoanService(LoanRepository loans, DomainEventPublisher eventPublisher, Clock clock) {
        this.loans = loans;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Loan shorten(PlayerId playerId, LoanId loanId, int weeks) {
        loans.lockPlayer(playerId);
        Loan loan = loans.findByIdForUpdate(loanId).filter(l -> l.isOwnedBy(playerId))
                .orElseThrow(() -> new LoanNotFoundException("No loan " + loanId));
        loan.shorten(weeks, clock.instant());
        loans.save(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return loan;
    }
}
