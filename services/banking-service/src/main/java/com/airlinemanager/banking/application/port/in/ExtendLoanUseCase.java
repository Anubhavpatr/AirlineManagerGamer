package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;

/**
 * Extends a loan's remaining term by whole weeks, up to the bank's longest term (round 10 brief, B2).
 *
 * @throws com.airlinemanager.banking.domain.exception.LoanNotFoundException   {@code banking.loan_not_found}
 * @throws com.airlinemanager.banking.domain.exception.PaymentPendingException {@code banking.payment_pending}
 * @throws com.airlinemanager.banking.domain.exception.LoanNotActiveException  {@code banking.loan_not_active}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException    {@code banking.invalid_term}
 */
public interface ExtendLoanUseCase {

    Loan extend(PlayerId playerId, LoanId loanId, int weeks);
}
