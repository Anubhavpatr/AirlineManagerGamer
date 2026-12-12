package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Plain reads of the player's loans. */
public class GetLoansService implements GetLoansQuery {

    private final LoanRepository loans;

    public GetLoansService(LoanRepository loans) {
        this.loans = loans;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Loan> loans(PlayerId playerId) {
        return loans.findByPlayer(playerId);
    }

    @Override
    @Transactional(readOnly = true)
    public Loan loan(PlayerId playerId, LoanId loanId) {
        return loans.findById(loanId).filter(l -> l.isOwnedBy(playerId))
                .orElseThrow(() -> new LoanNotFoundException("No loan " + loanId));
    }
}
