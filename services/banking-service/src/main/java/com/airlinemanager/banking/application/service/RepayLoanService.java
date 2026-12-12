package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.RepayLoanUseCase;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * A repayment request: lock order player ({@code banking.player:<playerId>}), then the loan row
 * ({@code PESSIMISTIC_WRITE}); the repayment row and its {@code wallet.DebitRequested} outbox row commit
 * together.
 */
public class RepayLoanService implements RepayLoanUseCase {

    private final LoanRepository loans;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public RepayLoanService(LoanRepository loans, DomainEventPublisher eventPublisher, Clock clock) {
        this.loans = loans;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public RequestId repay(PlayerId playerId, LoanId loanId, Long amount) {
        loans.lockPlayer(playerId);
        Loan loan = loans.findByIdForUpdate(loanId).filter(l -> l.isOwnedBy(playerId))
                .orElseThrow(() -> new LoanNotFoundException("No loan " + loanId));
        RequestId requestId = loan.requestRepayment(amount, clock.instant());
        loans.save(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return requestId;
    }
}
