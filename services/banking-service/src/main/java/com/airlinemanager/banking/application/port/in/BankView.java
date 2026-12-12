package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.Bank;

import java.util.List;

/**
 * A bank as one player sees it today: {@code availableToBorrow} is 0 while the bank is locked or the
 * player has a defaulted loan; {@code currentBp} is today's daily rate, {@code last7DaysBp} the 7 game
 * days ending today, oldest first.
 */
public record BankView(Bank bank, boolean unlocked, long availableToBorrow, int currentBp, List<Integer> last7DaysBp) {

    public BankView {
        last7DaysBp = List.copyOf(last7DaysBp);
    }
}
