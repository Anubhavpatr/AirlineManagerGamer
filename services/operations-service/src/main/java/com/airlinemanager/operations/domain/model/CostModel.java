package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Running costs of flying (ADR 0017; numbers ours, {@code app.operations.costs.*}). Per aircraft and
 * game day with {@code n} departures (each a round trip, two legs):
 * <ul>
 *   <li>flight-hour cost {@code flightHourPerCabinUnit × cabinUnits × flightHours}, with
 *       {@code flightHours = 2 × n × distanceKm / cruiseKmh} (fuel and crew, paid for every seat flown);</li>
 *   <li>departure fee {@code departureFee × 2 × n};</li>
 * </ul>
 * and per route {@code handlingPerPassenger × passengers carried} (both legs). Amounts are kept exact
 * (6 decimals for the one division) and rounded half down only at the end, by {@link #round}.
 * No staff, loans, taxes or maintenance in round 7 (checks are paid in Fleet).
 */
public final class CostModel {

    public static final String INVALID = "operations.invalid_cost_model";
    static final int SCALE = 6;

    private final long flightHourPerCabinUnit;
    private final long departureFee;
    private final long handlingPerPassenger;

    public CostModel(long flightHourPerCabinUnit, long departureFee, long handlingPerPassenger) {
        Preconditions.require(flightHourPerCabinUnit >= 0 && departureFee >= 0 && handlingPerPassenger >= 0, INVALID,
                "Cost rates must not be negative");
        this.flightHourPerCabinUnit = flightHourPerCabinUnit;
        this.departureFee = departureFee;
        this.handlingPerPassenger = handlingPerPassenger;
    }

    /** The brief's defaults: 30, 250, 6. */
    public static CostModel defaults() {
        return new CostModel(30, 250, 6);
    }

    /** Flight hours of {@code departures} round trips: {@code 2 × n × km / cruise}, 6 decimals, half down. */
    public static BigDecimal flightHours(int departures, long distanceKm, int cruiseKmh) {
        Preconditions.require(departures >= 0 && distanceKm >= 0, INVALID, "Departures and distance must not be negative");
        Preconditions.require(cruiseKmh > 0, INVALID, "Cruise speed must be positive");
        return BigDecimal.valueOf(2L * departures * distanceKm).divide(BigDecimal.valueOf(cruiseKmh), SCALE,
                RoundingMode.HALF_DOWN);
    }

    /** Flight-hour cost plus departure fees of one aircraft for {@code departures} round trips. Exact. */
    public BigDecimal aircraftCost(int cabinUnits, int departures, long distanceKm, int cruiseKmh) {
        Preconditions.require(cabinUnits >= 0, INVALID, "Cabin units must not be negative");
        BigDecimal hourCost = flightHours(departures, distanceKm, cruiseKmh)
                .multiply(BigDecimal.valueOf(flightHourPerCabinUnit * cabinUnits));
        return hourCost.add(BigDecimal.valueOf(departureFee * 2L * departures));
    }

    /** Handling of {@code passengers} carried (count both legs). */
    public BigDecimal handling(BigDecimal passengers) {
        return passengers.multiply(BigDecimal.valueOf(handlingPerPassenger));
    }

    /** Whole CASH, rounded half down (in the player's favour). */
    public static long round(BigDecimal costs) {
        return costs.setScale(0, RoundingMode.HALF_DOWN).longValueExact();
    }
}
