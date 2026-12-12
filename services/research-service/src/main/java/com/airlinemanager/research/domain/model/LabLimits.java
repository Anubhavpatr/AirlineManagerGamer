package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException;

/**
 * The amount range of one Lab conversion (ours): {@code minRp} (100,000) to
 * {@code maxRpPerLevel × (1 + labLevel)} (1,000,000 × (1 + labLevel)).
 */
public record LabLimits(long minRp, long maxRpPerLevel) {

    public LabLimits {
        Preconditions.require(minRp > 0, LabConversion.INVALID, "minRp is positive");
        Preconditions.require(maxRpPerLevel >= minRp, LabConversion.INVALID, "maxRpPerLevel is at least minRp");
    }

    public long maxRp(int labLevel) {
        Preconditions.require(labLevel >= 0 && labLevel <= ResearchItem.MAX_LEVEL, LabConversion.INVALID,
                "labLevel must be 0 to " + ResearchItem.MAX_LEVEL);
        return Math.multiplyExact(maxRpPerLevel, 1 + labLevel);
    }

    /** @throws LabAmountOutOfRangeException outside {@code [minRp, maxRp(labLevel)]} */
    public void requireWithin(long rp, int labLevel) {
        long max = maxRp(labLevel);
        if (rp < minRp || rp > max) {
            throw new LabAmountOutOfRangeException(rp, minRp, max);
        }
    }
}
