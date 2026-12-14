package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.PlayerId;

/**
 * The price of a market loan at today's rate and the player's rating (brief M-d). No side effects. The errors of
 * {@link TakeMarketLoanUseCase} except {@code forecast_pending} and {@code invalid_forecast}.
 *
 * @throws com.airlinemanager.banking.domain.exception.BankNotFoundException            {@code banking.bank_not_found}
 * @throws com.airlinemanager.banking.domain.exception.InvalidTermException             {@code banking.invalid_term}
 * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException           {@code banking.invalid_amount}
 * @throws com.airlinemanager.banking.domain.exception.BankLockedException              {@code banking.bank_locked}
 * @throws com.airlinemanager.banking.domain.exception.DefaultedException               {@code banking.defaulted}
 * @throws com.airlinemanager.banking.domain.exception.NoResultsYetException            {@code banking.no_results_yet}
 * @throws com.airlinemanager.banking.domain.exception.MarketCapacityExceededException {@code banking.market_capacity_exceeded}
 */
public interface QuoteMarketLoanQuery {

    MarketQuote quote(PlayerId playerId, BankId bankId, long principal, int termWeeks);
}
