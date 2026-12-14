package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.TakeMarketLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanUseCase;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanQuote;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.MarketStanding;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Takes a market loan in one transaction (brief M-b, ADR 0042). The request's own checks first (bank, term,
 * amount, forecast: no lock), then, in this <b>lock order</b>:
 * <ol>
 *   <li>the player's advisory xact lock {@code banking.player:<playerId>} (as an express loan);</li>
 *   <li>the player's {@code credit_rating} row (insert-if-absent, then {@code PESSIMISTIC_WRITE}): serialises the
 *       rating read here with a judgement that would change it;</li>
 * </ol>
 * then the standing read under them (unlocked, defaulted, market outstanding, a pending forecast, recent results),
 * the new loan, its forecast row and the {@code wallet.CreditRequested} outbox row. Judging takes the rating row
 * and then forecast rows, never the player lock, so the orders do not cross.
 */
public class TakeMarketLoanService implements TakeMarketLoanUseCase {

    private final BankCatalogue catalogue;
    private final UnlockedBanks unlockedBanks;
    private final LoanRepository loans;
    private final CreditRatings ratings;
    private final MarketForecasts forecasts;
    private final StructuralProfits profits;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public TakeMarketLoanService(BankCatalogue catalogue, UnlockedBanks unlockedBanks, LoanRepository loans,
                                 CreditRatings ratings, MarketForecasts forecasts, StructuralProfits profits,
                                 GameClockRepository clocks, DomainEventPublisher eventPublisher, Clock clock) {
        this.catalogue = catalogue;
        this.unlockedBanks = unlockedBanks;
        this.loans = loans;
        this.ratings = ratings;
        this.forecasts = forecasts;
        this.profits = profits;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Loan take(TakeMarketLoanCommand command) {
        Bank bank = MarketLoanReads.bank(catalogue, command.bankId());
        Instant now = clock.instant();
        LocalDate today = clocks.current().gameDayAt(now);
        int dailyRateBp = DailyRates.rateBp(bank, today);
        LoanQuote.of(bank, dailyRateBp, command.principal(), command.termWeeks()); // term and amount, before locks
        MarketForecast.requireValid(command.forecast());

        loans.lockPlayer(command.playerId());
        CreditRating rating = ratings.lockOrCreate(command.playerId(), now);
        List<Loan> playerLoans = loans.findByPlayer(command.playerId());
        boolean unlocked = unlockedBanks.findByPlayer(command.playerId()).contains(bank.id());
        BorrowerStanding standing = BorrowerStanding.of(bank, unlocked, playerLoans);
        MarketStanding market = new MarketStanding(rating.rating(), MarketStanding.marketOutstanding(playerLoans),
                forecasts.findPending(command.playerId()).isPresent(),
                MarketLoanReads.hasRecentResults(profits, command.playerId(), today));
        MarketQuote quote = MarketQuote.of(bank, dailyRateBp, command.principal(), command.termWeeks(),
                rating.rating(), today);
        Loan loan = Loan.takeMarket(LoanId.newId(), command.playerId(), bank, quote, standing, market,
                command.forecast(), now);
        loans.insert(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return loan;
    }
}
