package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

/** Shortens a loan. Lock order: player, then the loan row. No event (nothing leaves the context). */
public class ShortenLoanService implements ShortenLoanUseCase {

    private final LoanRepository loans;

    public ShortenLoanService(LoanRepository loans) {
        this.loans = loans;
    }

    @Override
    @Transactional
    public Loan shorten(PlayerId playerId, LoanId loanId, int weeks) {
        loans.lockPlayer(playerId);
        Loan loan = loans.findByIdForUpdate(loanId).filter(l -> l.isOwnedBy(playerId))
                .orElseThrow(() -> new LoanNotFoundException("No loan " + loanId));
        loan.shorten(weeks);
        loans.save(loan);
        return loan;
    }
}
