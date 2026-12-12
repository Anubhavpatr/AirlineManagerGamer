package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A bank's daily annual rate: a pure function of the bank and the game day, the same on every replica,
 * with no stored state (brief section B; source: the rate changes every day within a band, 7 days of
 * history are shown; the function is ours).
 *
 * <pre>
 * hash(bank, d)  = FNV-1a 64-bit of the UTF-8 bytes of "&lt;bankId&gt;:&lt;d as epoch day&gt;", unsigned, mod 10,001
 *                  → 0..10,000 (offset basis 0xcbf29ce484222325, prime 0x100000001b3)
 * rate(bank, d)  = minBp + floor((maxBp − minBp) × (hash(d−1) + hash(d) + hash(d+1)) / 30,000)
 * </pre>
 *
 * The mean of three neighbouring days smooths the curve; the result is always within
 * {@code [minBp, maxBp]}. Never change the function: past rates of open loans are stored, but the
 * history players see would change.
 */
public final class DailyRates {

    public static final int HASH_RANGE = 10_000;
    static final long FNV_OFFSET = 0xcbf29ce484222325L;
    static final long FNV_PRIME = 0x100000001b3L;
    public static final int HISTORY_DAYS = 7;

    private DailyRates() {
    }

    /** 0..10,000 for {@code bank} on {@code day}. */
    public static int hash(BankId bank, LocalDate day) {
        Preconditions.requireNonNull(bank, Bank.INVALID, "bank is required");
        Preconditions.requireNonNull(day, Bank.INVALID, "day is required");
        long h = FNV_OFFSET;
        for (byte b : (bank.code() + ":" + day.toEpochDay()).getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xff);
            h *= FNV_PRIME;
        }
        return (int) Long.remainderUnsigned(h, HASH_RANGE + 1L);
    }

    /** The annual rate in basis points of {@code bank} on game day {@code day}. */
    public static int rateBp(Bank bank, LocalDate day) {
        long sum = (long) hash(bank.id(), day.minusDays(1)) + hash(bank.id(), day) + hash(bank.id(), day.plusDays(1));
        long spread = bank.maxRateBp() - bank.minRateBp();
        return (int) (bank.minRateBp() + spread * sum / (3L * HASH_RANGE));
    }

    /** The rates of the 7 game days ending with {@code today}, oldest first. */
    public static List<Integer> lastDays(Bank bank, LocalDate today) {
        List<Integer> rates = new ArrayList<>(HISTORY_DAYS);
        for (int i = HISTORY_DAYS - 1; i >= 0; i--) {
            rates.add(rateBp(bank, today.minusDays(i)));
        }
        return List.copyOf(rates);
    }
}
