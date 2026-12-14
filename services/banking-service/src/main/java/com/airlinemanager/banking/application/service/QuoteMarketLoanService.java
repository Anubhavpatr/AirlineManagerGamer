package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.QuoteMarketLoanQuery;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.MarketStanding;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A market quote at today's rate and the player's rating: plain reads, writes nothing (no rating row created). */
public class QuoteMarketLoanService implements QuoteMarketLoanQuery {

    private final BankCatalogue catalogue;
    private final UnlockedBanks unlockedBanks;
    private final LoanRepository loans;
    private final CreditRatings ratings;
    private final StructuralProfits profits;
    private final GameClockRepository clocks;
    private final Clock clock;

    public QuoteMarketLoanService(BankCatalogue catalogue, UnlockedBanks unlockedBanks, LoanRepository loans,
                                  CreditRatings ratings, StructuralProfits profits, GameClockRepository clocks,
                                  Clock clock) {
        this.catalogue = catalogue;
        this.unlockedBanks = unlockedBanks;
        this.loans = loans;
        this.ratings = ratings;
        this.profits = profits;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public MarketQuote quote(PlayerId playerId, BankId bankId, long principal, int termWeeks) {
        Bank bank = MarketLoanReads.bank(catalogue, bankId);
        Instant now = clock.instant();
        LocalDate today = clocks.current().gameDayAt(now);
        CreditRating rating = ratings.find(playerId).orElseGet(() -> CreditRating.start(playerId, now));
        MarketQuote quote = MarketQuote.of(bank, DailyRates.rateBp(bank, today), principal, termWeeks,
                rating.rating(), today);
        List<Loan> playerLoans = loans.findByPlayer(playerId);
        BorrowerStanding standing = BorrowerStanding.of(bank,
                unlockedBanks.findByPlayer(playerId).contains(bank.id()), playerLoans);
        if (!standing.bankUnlocked()) {
            throw new BankLockedException("Bank " + bank.id() + " needs research " + bank.unlockResearchId());
        }
        if (standing.hasDefaultedLoan()) {
            throw new DefaultedException("A defaulted loan must be repaid before a new loan");
        }
        new MarketStanding(rating.rating(), MarketStanding.marketOutstanding(playerLoans), false,
                MarketLoanReads.hasRecentResults(profits, playerId, today)).requireQuotable(principal);
        return quote;
    }
}
