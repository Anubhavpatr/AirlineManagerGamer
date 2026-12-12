package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.BankView;
import com.airlinemanager.banking.application.port.in.GetBanksQuery;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Read model of the banks for one player: plain reads, no locks. Rates are today's game day. */
public class GetBanksService implements GetBanksQuery {

    private final BankCatalogue catalogue;
    private final UnlockedBanks unlockedBanks;
    private final LoanRepository loans;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetBanksService(BankCatalogue catalogue, UnlockedBanks unlockedBanks, LoanRepository loans,
                           GameClockRepository clocks, Clock clock) {
        this.catalogue = catalogue;
        this.unlockedBanks = unlockedBanks;
        this.loans = loans;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BankView> banks(PlayerId playerId) {
        LocalDate today = clocks.current().gameDayAt(clock.instant());
        Set<BankId> unlocked = unlockedBanks.findByPlayer(playerId);
        List<Loan> playerLoans = loans.findByPlayer(playerId);
        return catalogue.findAll().stream().map(bank -> view(bank, unlocked.contains(bank.id()), playerLoans, today))
                .toList();
    }

    static BankView view(Bank bank, boolean unlockedByResearch, List<Loan> playerLoans, LocalDate today) {
        BorrowerStanding standing = BorrowerStanding.of(bank, unlockedByResearch, playerLoans);
        long available = standing.bankUnlocked() && !standing.hasDefaultedLoan()
                ? bank.availableToBorrow(standing.outstandingAtBank()) : 0;
        return new BankView(bank, standing.bankUnlocked(), available, DailyRates.rateBp(bank, today),
                DailyRates.lastDays(bank, today));
    }
}
