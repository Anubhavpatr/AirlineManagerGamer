package com.airlinemanager.research.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.research.*} (ADR 0026). Every game-design number lives here; the domain objects built from
 * them reject bad values, so the service fails at startup.
 */
@ConfigurationProperties(prefix = "app.research")
public record ResearchProperties(Budget budget, Duration completionInterval, Duration paymentTimeout,
                                 Duration paymentTimeoutInterval, int durationDivisor, Lab lab) {

    /** Daily budget {@code base + perLabLevel × labLevel}, how often the job runs and how far it catches up. */
    public record Budget(long base, long perLabLevel, Duration interval, int catchUpDays) {
    }

    /** Lab amount range: {@code minRp} to {@code maxRpPerLevel × (1 + labLevel)}. */
    public record Lab(long minRp, long maxRpPerLevel) {
    }
}
