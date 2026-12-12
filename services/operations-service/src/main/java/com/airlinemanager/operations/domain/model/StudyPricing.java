package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Study fees (ours): a simulation costs a flat fee; an audit {@code feePerStar × trafficStars} of the destination. */
public record StudyPricing(long simulationFee, long auditFeePerStar) {

    public StudyPricing {
        Preconditions.require(simulationFee > 0 && auditFeePerStar > 0, MarketStudy.INVALID, "Study fees must be positive");
    }

    public long auditFee(int destinationTrafficStars) {
        Preconditions.require(destinationTrafficStars >= 1 && destinationTrafficStars <= 5, MarketStudy.INVALID,
                "Traffic stars are 1 to 5");
        return auditFeePerStar * destinationTrafficStars;
    }
}
