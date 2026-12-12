package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * At least {@code count} non-bonus GENERAL items of {@code level} must be DONE. Level {@code n+1}
 * items carry {@code {n, 3}}; aircraft of runway category 8, 9, 10 carry {@code {2|3|4, 1}}.
 */
public record GeneralRequirement(int level, int count) {

    public GeneralRequirement {
        Preconditions.require(level >= 1 && level <= ResearchItem.MAX_LEVEL, ResearchItem.INVALID,
                "General requirement level must be 1 to " + ResearchItem.MAX_LEVEL);
        Preconditions.require(count >= 1, ResearchItem.INVALID, "General requirement count must be at least 1");
    }
}
