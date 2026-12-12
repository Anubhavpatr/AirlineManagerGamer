package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;

/**
 * Shortens a loan's remaining term by whole weeks, same rate.
 *
 * @throws com.airlinemanager.banking.domain.exception.LoanNotFoundException   {@code banking.loan_not_found}
 * @throws com.airlinemanager.banking.domain.exception.PaymentPendingException {@code banking.payment_pending}
 * @throws com.airlinemanager.banking.domain.exception.LoanNotActiveException  {@code banking.loan_not_active}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException    {@code banking.invalid_term}
 */
public interface ShortenLoanUseCase {

    Loan shorten(PlayerId playerId, LoanId loanId, int weeks);
}
