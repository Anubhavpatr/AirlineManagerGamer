package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Passengers per game week, each way, per class (whole numbers). */
public record WeeklyDemand(long economy, long business, long first) {

    public WeeklyDemand {
        Preconditions.require(economy >= 0 && business >= 0 && first >= 0, DemandEstimator.INVALID,
                "Demand must not be negative");
    }

    public long total() {
        return economy + business + first;
    }
}
