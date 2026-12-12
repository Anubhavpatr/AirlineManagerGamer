package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.BankView;
import com.airlinemanager.banking.domain.model.Bank;

import java.util.List;

/** One bank of {@code GET /api/banking/banks} (brief section B, frozen). Rates in basis points. */
record BankResponse(String bankId, String name, boolean unlocked, String unlockResearchId, long maxOutstanding,
                    long availableToBorrow, List<Integer> termsWeeks, Rate rate) {

    record Rate(int currentBp, int minBp, int maxBp, List<Integer> last7DaysBp) {
    }

    static BankResponse from(BankView v) {
        Bank b = v.bank();
        return new BankResponse(b.id().code(), b.name(), v.unlocked(), b.unlockResearchId(), b.maxOutstanding(),
                v.availableToBorrow(), b.termsWeeks(), new Rate(v.currentBp(), b.minRateBp(), b.maxRateBp(),
                v.last7DaysBp()));
    }
}
