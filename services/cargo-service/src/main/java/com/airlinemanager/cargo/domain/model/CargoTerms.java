package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What a route offers cargo (round 13 brief C-b, all ours): its distance and the market sizes of its two ends. Demand
 * is in tonnes per game day and direction (the two legs are symmetric); rates are whole CASH per tonne.
 */
public record CargoTerms(long distanceKm, MarketSize fromSize, MarketSize toSize) {

    public static final String INVALID = "cargo.invalid_terms";
    private static final long BASIS_POINTS = 10_000;

    public CargoTerms {
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        Preconditions.requireNonNull(fromSize, INVALID, "fromSize is required");
        Preconditions.requireNonNull(toSize, INVALID, "toSize is required");
    }

    /** {@code (fromMarketSize + toMarketSize) × band}: 3 below 1,000 km, 5 up to 3,999 km, 7 from 4,000 km. */
    public long demandPerDay() {
        int band = distanceKm < 1_000 ? 3 : distanceKm < 4_000 ? 5 : 7;
        return (long) (fromSize.value() + toSize.value()) * band;
    }

    public long referenceRate() {
        return 60 + distanceKm / 10;
    }

    /** {@code ceil(referenceRate / 2)}. */
    public long minRate() {
        return (referenceRate() + 1) / 2;
    }

    public long maxRate() {
        return 2 * referenceRate();
    }

    public boolean allows(long rate) {
        return rate >= minRate() && rate <= maxRate();
    }

    /** {@code clamp(20,000 − floor(10,000 × rate / referenceRate), 0, 15,000)}. */
    public long rateFactorBp(long rate) {
        return Math.max(0, Math.min(15_000, 20_000 - BASIS_POINTS * rate / referenceRate()));
    }

    /** Tonnes per direction shippers want to send at {@code rate}. */
    public long demandAt(long rate) {
        return demandPerDay() * rateFactorBp(rate) / BASIS_POINTS;
    }

    /** {@link #demandAt} moved by {@code COVERAGE} (±10 %). */
    public long demandCaptured(long rate, int coverage) {
        return demandAt(rate) * (BASIS_POINTS + 2L * (coverage - CargoSettings.NEUTRAL_POINTS)) / BASIS_POINTS;
    }

    /** Revenue of {@code tonnes} at {@code rate}, moved by {@code TRANSIT} (±10 %). */
    public static long revenue(long tonnes, long rate, int transit) {
        return tonnes * rate * (BASIS_POINTS + 2L * (transit - CargoSettings.NEUTRAL_POINTS)) / BASIS_POINTS;
    }

    /** One round trip of a freighter: {@code 2 × (150 + floor(cargoTonnes × distanceKm / 40))}. */
    public long flightCost(int cargoTonnes) {
        return 2 * (150 + cargoTonnes * distanceKm / 40);
    }
}
