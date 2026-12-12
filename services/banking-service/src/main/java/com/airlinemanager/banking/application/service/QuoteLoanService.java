package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.QuoteLoanQuery;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.LoanQuote;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** A quote at today's rate: reads only, writes nothing. */
public class QuoteLoanService implements QuoteLoanQuery {

    private final BankCatalogue catalogue;
    private final GameClockRepository clocks;
    private final Clock clock;

    public QuoteLoanService(BankCatalogue catalogue, GameClockRepository clocks, Clock clock) {
        this.catalogue = catalogue;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public LoanQuote quote(BankId bankId, long principal, int termWeeks) {
        Bank bank = catalogue.findById(bankId).orElseThrow(() -> new BankNotFoundException("No bank " + bankId));
        return LoanQuote.of(bank, DailyRates.rateBp(bank, clocks.current().gameDayAt(clock.instant())), principal,
                termWeeks);
    }
}
