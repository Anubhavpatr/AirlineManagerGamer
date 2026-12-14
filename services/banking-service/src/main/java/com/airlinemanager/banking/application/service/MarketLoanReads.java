package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.MarketRules;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.LocalDate;

/** Reads shared by the market quote and the market loan. */
final class MarketLoanReads {

    private MarketLoanReads() {
    }

    static Bank bank(BankCatalogue catalogue, BankId bankId) {
        return catalogue.findById(bankId).orElseThrow(() -> new BankNotFoundException("No bank " + bankId));
    }

    /** A structural profit of the player in {@code today − 7 .. today}. */
    static boolean hasRecentResults(StructuralProfits profits, PlayerId playerId, LocalDate today) {
        return profits.anyBetween(playerId, today.minusDays(MarketRules.RESULTS_WINDOW_DAYS), today);
    }
}
