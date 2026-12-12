package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * The Lab's R$-to-CASH rate of a game day (ours): {@code 500 + (hash(day) mod 501)} per mille, so 0.5
 * to 1.0 CASH per R$. Stateless and the same on every replica. {@code hash} is the 64-bit FNV-1a of the
 * UTF-8 bytes of {@code "lab:" + ISO date} (offset basis {@code 0xcbf29ce484222325}, prime
 * {@code 0x100000001b3}), taken as an unsigned number. Never change it: past conversions store their rate,
 * but the shown history would move.
 */
public final class LabRate {

    public static final int MIN_PER_MILLE = 500;
    public static final int MAX_PER_MILLE = 1000;

    private LabRate() {
    }

    public static int perMille(LocalDate gameDay) {
        Preconditions.requireNonNull(gameDay, LabConversion.INVALID, "gameDay is required");
        long spread = MAX_PER_MILLE - MIN_PER_MILLE + 1; // 501
        return MIN_PER_MILLE + (int) Long.remainderUnsigned(hash("lab:" + gameDay), spread);
    }

    /** {@code floor(rp × perMille / 1000)} CASH. */
    public static long cashFor(long rp, int perMille) {
        Preconditions.require(rp >= 0, LabConversion.INVALID, "rp is not negative");
        Preconditions.require(perMille >= MIN_PER_MILLE && perMille <= MAX_PER_MILLE, LabConversion.INVALID,
                "rate must be " + MIN_PER_MILLE + " to " + MAX_PER_MILLE + " per mille");
        return Math.multiplyExact(rp, perMille) / 1000;
    }

    static long hash(String value) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xff);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
