package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.exception.InvalidTermException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.List;
import java.util.Optional;

/**
 * A bank: reference data seeded by migration (read-only, no events), numbers ours (brief section B).
 * A bank without {@code unlockResearchId} is open from the start (the starter bank, source).
 *
 * @param maxOutstanding the most a player may owe this bank at once (sum of the remaining amounts)
 * @param termsWeeks     the terms on offer, ascending
 * @param minRateBp      lower end of the annual rate band, basis points
 * @param maxRateBp      upper end of the annual rate band, basis points
 */
public record Bank(BankId id, String name, String unlockResearchId, long maxOutstanding, List<Integer> termsWeeks,
                   int minRateBp, int maxRateBp) {

    public static final String INVALID = "banking.invalid_bank";

    public Bank {
        Preconditions.requireNonNull(id, INVALID, "id is required");
        Preconditions.requireNonBlank(name, INVALID, "name is required");
        Preconditions.require(maxOutstanding > 0, INVALID, "maxOutstanding must be positive");
        Preconditions.require(termsWeeks != null && !termsWeeks.isEmpty(), INVALID, "a bank offers terms");
        termsWeeks = List.copyOf(termsWeeks);
        for (int i = 0; i < termsWeeks.size(); i++) {
            Preconditions.require(termsWeeks.get(i) >= 1 && (i == 0 || termsWeeks.get(i) > termsWeeks.get(i - 1)),
                    INVALID, "terms are positive and ascending");
        }
        Preconditions.require(minRateBp > 0 && maxRateBp >= minRateBp, INVALID, "0 < minRateBp <= maxRateBp");
        unlockResearchId = unlockResearchId == null || unlockResearchId.isBlank() ? null : unlockResearchId;
    }

    /** Open from the start: no research needed. */
    public boolean isStarter() {
        return unlockResearchId == null;
    }

    public Optional<String> unlockResearch() {
        return Optional.ofNullable(unlockResearchId);
    }

    /** @throws InvalidTermException {@code banking.invalid_term} if the bank does not offer {@code weeks} */
    public void requireTerm(int weeks) {
        if (!termsWeeks.contains(weeks)) {
            throw new InvalidTermException("Bank " + id + " offers terms " + termsWeeks + " weeks, not " + weeks);
        }
    }

    /** The longest term on offer (the last of the ascending {@code termsWeeks}): the bound of an extension. */
    public int longestTermWeeks() {
        return termsWeeks.get(termsWeeks.size() - 1);
    }

    /** What the player may still borrow here given what they owe the bank now; never below 0. */
    public long availableToBorrow(long outstanding) {
        return Math.max(0, maxOutstanding - Math.max(0, outstanding));
    }
}
