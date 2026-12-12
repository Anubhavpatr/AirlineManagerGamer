package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.LoanQuote;

/**
 * The price of a loan at today's rate. No side effects. Checks the bank, the term and the minimum; not
 * the lock, the limit or a default (those are checked when the loan is taken).
 *
 * @throws com.airlinemanager.banking.domain.exception.BankNotFoundException  {@code banking.bank_not_found}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException   {@code banking.invalid_term}
 * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException {@code banking.invalid_amount}
 */
public interface QuoteLoanQuery {

    LoanQuote quote(BankId bankId, long principal, int termWeeks);
}
