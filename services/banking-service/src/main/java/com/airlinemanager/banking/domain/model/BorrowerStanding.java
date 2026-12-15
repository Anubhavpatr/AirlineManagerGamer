package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collection;

/**
 * What a new loan is checked against, read under the player's lock: is the bank unlocked, how much the
 * player owes it now, and whether any of the player's loans (at any bank) is defaulted.
 */
public record BorrowerStanding(boolean bankUnlocked, long outstandingAtBank, boolean hasDefaultedLoan) {

    public BorrowerStanding {
        Preconditions.require(outstandingAtBank >= 0, Loan.INVALID, "outstanding is never negative");
    }

    /**
     * From the player's loans; the outstanding counts express loans only (round 12: market loans have their own
     * capacity, brief M-a); a defaulted loan of either kind counts. {@code unlocked}: the bank is the starter bank or in the player's replica.
     */
    public static BorrowerStanding of(Bank bank, boolean unlocked, Collection<Loan> playerLoans) {
        long outstanding = playerLoans.stream().filter(l -> l.kind() == LoanKind.EXPRESS)
                .filter(l -> l.bankId().equals(bank.id()))
                .mapToLong(Loan::outstanding).sum();
        boolean defaulted = playerLoans.stream().anyMatch(l -> l.status() == LoanStatus.DEFAULTED);
        return new BorrowerStanding(bank.isStarter() || unlocked, outstanding, defaulted);
    }
}
