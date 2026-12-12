package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;

/**
 * Asks the wallet for a repayment of a loan; the remainder drops when the wallet has debited it.
 *
 * @throws com.airlinemanager.banking.domain.exception.LoanNotFoundException   {@code banking.loan_not_found}
 * @throws com.airlinemanager.banking.domain.exception.PaymentPendingException {@code banking.payment_pending}
 * @throws com.airlinemanager.banking.domain.exception.LoanNotActiveException  {@code banking.loan_not_active}
 * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException  {@code banking.invalid_amount}
 */
public interface RepayLoanUseCase {

    /** @param amount the amount, or {@code null} for the exact remainder ("repay all") */
    RequestId repay(PlayerId playerId, LoanId loanId, Long amount);
}
