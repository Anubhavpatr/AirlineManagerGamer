package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.util.List;

/** The player's loans. Another player's loan is not found. */
public interface GetLoansQuery {

    /** Newest first. */
    List<Loan> loans(PlayerId playerId);

    /** @throws com.airlinemanager.banking.domain.exception.LoanNotFoundException {@code banking.loan_not_found} */
    Loan loan(PlayerId playerId, LoanId loanId);
}
