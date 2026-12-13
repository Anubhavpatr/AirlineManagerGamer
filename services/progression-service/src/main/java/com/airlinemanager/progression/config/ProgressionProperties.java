package com.airlinemanager.progression.config;

import com.airlinemanager.progression.domain.model.StarRules;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * {@code app.progression.*} (ADR 0030).
 *
 * @param starThresholds      CASH per day for 1..10 stars (default: the brief's numbers)
 * @param rankingInterval     how often the ranking job looks for a due snapshot
 * @param rankPublishInterval how often unpublished ranking entries are published
 */
@ConfigurationProperties(prefix = "app.progression")
public record ProgressionProperties(List<Long> starThresholds, Duration rankingInterval,
                                    Duration rankPublishInterval) {

    StarRules starRules() {
        return starThresholds == null || starThresholds.isEmpty() ? StarRules.defaults()
                : new StarRules(starThresholds);
    }
}
