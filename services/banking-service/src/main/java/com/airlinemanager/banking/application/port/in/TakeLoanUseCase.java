package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Loan;

/**
 * Takes a loan: {@code PENDING_DISBURSEMENT} until the wallet has credited the principal.
 *
 * @throws com.airlinemanager.banking.domain.exception.BankNotFoundException    {@code banking.bank_not_found}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException     {@code banking.invalid_term}
 * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException   {@code banking.invalid_amount}
 * @throws com.airlinemanager.banking.domain.exception.BankLockedException      {@code banking.bank_locked}
 * @throws com.airlinemanager.banking.domain.exception.DefaultedException       {@code banking.defaulted}
 * @throws com.airlinemanager.banking.domain.exception.AmountOverLimitException {@code banking.amount_over_limit}
 */
public interface TakeLoanUseCase {

    Loan take(TakeLoanCommand command);
}
