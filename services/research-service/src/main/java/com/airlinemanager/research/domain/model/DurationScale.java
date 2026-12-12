package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;

/**
 * Divides every research duration ({@code app.research.duration-divisor}, 1 in the game, larger in CI
 * so a research completes in seconds). Never below one second.
 */
public record DurationScale(int divisor) {

    public static final DurationScale REAL = new DurationScale(1);

    public DurationScale {
        Preconditions.require(divisor >= 1, ResearchItem.INVALID, "The duration divisor is at least 1");
    }

    public Duration apply(Duration duration) {
        Duration scaled = duration.dividedBy(divisor);
        return scaled.compareTo(Duration.ofSeconds(1)) < 0 ? Duration.ofSeconds(1) : scaled;
    }
}
