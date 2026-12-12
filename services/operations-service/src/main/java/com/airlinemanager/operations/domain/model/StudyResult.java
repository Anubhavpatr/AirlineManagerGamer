package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** What a completed {@link MarketStudy} found, computed with the same functions as settlement. */
public sealed interface StudyResult {

    /** The market view of the route at the simulated fares, with the supply at payment time. */
    record Simulation(MarketEstimate estimate) implements StudyResult {
        public Simulation {
            Preconditions.requireNonNull(estimate, MarketStudy.INVALID, "estimate is required");
        }
    }

    /** Per class the ideal (reference) fare and what it brings if every passenger is carried. */
    record Audit(long distanceKm, PerClass<AuditFigures> classes) implements StudyResult {
        public Audit {
            Preconditions.requireNonNull(classes, MarketStudy.INVALID, "classes are required");
        }

        public static Audit of(MarketTerms terms, DemandModel demand) {
            PerClass<Long> base = demand.baseWeeklyDemand(terms);
            Fares ideal = demand.referenceFares(terms.distanceKm());
            return new Audit(terms.distanceKm(), PerClass.of(c -> new AuditFigures(ideal.of(c), base.get(c),
                    DemandModel.dailyDemandAt(base.get(c), ideal.of(c), ideal.of(c)),
                    2 * base.get(c) * ideal.of(c))));
        }
    }

    /**
     * @param weeklyDemand   each way, at the ideal fare
     * @param weeklyTurnover both legs, all demand carried: {@code 2 × weeklyDemand × idealFare}
     */
    record AuditFigures(long idealFare, long weeklyDemand, long demandPerDay, long weeklyTurnover) {
    }
}
