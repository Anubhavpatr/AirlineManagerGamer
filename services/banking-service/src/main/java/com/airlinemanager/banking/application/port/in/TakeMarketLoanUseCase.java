package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Loan;

/**
 * Takes a market loan (brief M-b): {@code PENDING_DISBURSEMENT} until the wallet has credited the principal, as an
 * express loan.
 *
 * @throws com.airlinemanager.banking.domain.exception.BankNotFoundException            {@code banking.bank_not_found}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException             {@code banking.invalid_term}
 * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException           {@code banking.invalid_amount}
 * @throws com.airlinemanager.banking.domain.exception.InvalidForecastException         {@code banking.invalid_forecast}
 * @throws com.airlinemanager.banking.domain.exception.BankLockedException              {@code banking.bank_locked}
 * @throws com.airlinemanager.banking.domain.exception.DefaultedException               {@code banking.defaulted}
 * @throws com.airlinemanager.banking.domain.exception.ForecastPendingException         {@code banking.forecast_pending}
 * @throws com.airlinemanager.banking.domain.exception.NoResultsYetException            {@code banking.no_results_yet}
 * @throws com.airlinemanager.banking.domain.exception.MarketCapacityExceededException {@code banking.market_capacity_exceeded}
 */
public interface TakeMarketLoanUseCase {

    Loan take(TakeMarketLoanCommand command);
}
