package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Weekly passenger demand on a route, each way, shown by an audit (ADR 0015). A placeholder until
 * phase 7 (operations) owns demand:
 * {@code total = round(weeklyFactor × sqrt(paxA × paxB) / (distanceKm / 1000 + 1))}, split
 * business = floor(total × businessPercent / 100), first = floor(total × firstPercent / 100),
 * economy = the rest, so the parts always add up to the total. Defaults 0.001 and 80 / 15 / 5.
 */
public record DemandEstimator(double weeklyFactor, int economyPercent, int businessPercent, int firstPercent) {

    public static final String INVALID = "network.invalid_demand_estimator";

    public DemandEstimator {
        Preconditions.require(Double.isFinite(weeklyFactor) && weeklyFactor >= 0, INVALID,
                "Weekly factor must be a finite number >= 0");
        Preconditions.require(economyPercent >= 0 && businessPercent >= 0 && firstPercent >= 0, INVALID,
                "Class shares must not be negative");
        Preconditions.require(economyPercent + businessPercent + firstPercent == 100, INVALID,
                "Class shares must add up to 100");
    }

    /** The total weekly demand each way between two airports {@code distanceKm} apart. */
    public long totalFor(long annualPassengersA, long annualPassengersB, long distanceKm) {
        Preconditions.require(annualPassengersA >= 0 && annualPassengersB >= 0, INVALID,
                "Yearly passengers must not be negative");
        Preconditions.require(distanceKm >= 0, INVALID, "Distance must not be negative");
        double gravity = Math.sqrt((double) annualPassengersA) * Math.sqrt((double) annualPassengersB);
        return Math.round(weeklyFactor * gravity / (distanceKm / 1000.0 + 1.0));
    }

    public WeeklyDemand estimate(AirportMarket a, AirportMarket b, long distanceKm) {
        return split(totalFor(a.annualPassengers(), b.annualPassengers(), distanceKm));
    }

    /** Splits a total over the three classes; the parts add up to {@code total}. */
    public WeeklyDemand split(long total) {
        Preconditions.require(total >= 0, INVALID, "Total demand must not be negative");
        long business = total * businessPercent / 100;
        long first = total * firstPercent / 100;
        return new WeeklyDemand(total - business - first, business, first);
    }
}
