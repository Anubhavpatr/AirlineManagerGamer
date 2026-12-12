package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeLoanUseCase;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanQuote;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Takes a loan in one transaction: quote (term and amount checked before any lock), the player's advisory
 * xact lock {@code banking.player:<playerId>}, then the standing (unlocked, outstanding at the bank, any
 * defaulted loan) read under it, the new loan and its {@code wallet.CreditRequested} outbox row. The only
 * lock is the player's (the loan row is new).
 */
public class TakeLoanService implements TakeLoanUseCase {

    private final BankCatalogue catalogue;
    private final UnlockedBanks unlockedBanks;
    private final LoanRepository loans;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public TakeLoanService(BankCatalogue catalogue, UnlockedBanks unlockedBanks, LoanRepository loans,
                           GameClockRepository clocks, DomainEventPublisher eventPublisher, Clock clock) {
        this.catalogue = catalogue;
        this.unlockedBanks = unlockedBanks;
        this.loans = loans;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Loan take(TakeLoanCommand command) {
        Bank bank = catalogue.findById(command.bankId())
                .orElseThrow(() -> new BankNotFoundException("No bank " + command.bankId()));
        Instant now = clock.instant();
        LoanQuote quote = LoanQuote.of(bank, DailyRates.rateBp(bank, clocks.current().gameDayAt(now)),
                command.principal(), command.termWeeks());

        loans.lockPlayer(command.playerId());
        boolean unlocked = unlockedBanks.findByPlayer(command.playerId()).contains(bank.id());
        BorrowerStanding standing = BorrowerStanding.of(bank, unlocked, loans.findByPlayer(command.playerId()));
        Loan loan = Loan.take(LoanId.newId(), command.playerId(), bank, quote, standing, now);
        loans.insert(loan);
        eventPublisher.publish(loan.pullDomainEvents());
        return loan;
    }
}
