package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ExtendLoanUseCase;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Extends a loan (round 10 brief, B2). Lock order as shorten: the player's advisory xact lock, then the loan row
 * ({@code PESSIMISTIC_WRITE}); the bank is reference data (plain read). Publishes {@code banking.LoanTermsChanged}
 * ({@code EXTEND}) through the outbox.
 */
public class ExtendLoanService implements ExtendLoanUseCase {

    private final LoanRepository loans;
    private final BankCatalogue banks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public ExtendLoanService(LoanRepository loans, BankCatalogue banks, DomainEventPublisher eventPublisher,
                             Clock clock) {
        this.loans = loans;
        this.banks = banks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Loan extend(PlayerId playerId, LoanId loanId, int weeks) {
        loans.lockPlayer(playerId);
        Loan loan = loans.findByIdForUpdate(loanId).filter(l -> l.isOwnedBy(playerId))
                .orElseThrow(() -> new LoanNotFoundException("No loan " + loanId));
        Bank bank = banks.findById(loan.bankId())
                .orElseThrow(() -> new IllegalStateException("Bank " + loan.bankId() + " of loan " + loanId + " is gone"));
        loan.extend(weeks, bank.longestTermWeeks(), clock.instant());
        loans.save(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return loan;
    }
}
