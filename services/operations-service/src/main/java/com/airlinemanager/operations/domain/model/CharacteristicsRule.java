package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The passenger characteristics of one game day (round 9 brief, B4; formulas ours). Pure: the same flights,
 * spending level {@code L} and allocated research points {@code A[c]} give the same values.
 *
 * <ul>
 *   <li>{@code VALUE_FOR_MONEY = 1000 × (1.5 − R) + A}, {@code R} = seat-weighted mean of {@code fare / reference};</li>
 *   <li>{@code COMFORT = 2000 × P + L / 2 + A}, {@code P = (2 × business + 3 × first) / cabinUnits} (weighted by
 *       departures);</li>
 *   <li>{@code RELIABILITY = 1000 × (1 − U) / 0.4 + L / 2 + A}, {@code U} = mean utilisation
 *       {@code min(1, departuresPerWeek × roundTripMinutes / 10,080)} of the aircraft that flew, 0.8 without a
 *       round trip;</li>
 *   <li>{@code ONBOARD_EXPERIENCE = 500 + L + A};</li>
 *   <li>{@code EXTRAS = 1000 × E − 500 − L + A}, {@code E} = economy share of the seats flown;</li>
 *   <li>{@code SAFETY = 500}.</li>
 * </ul>
 * Values are rounded half up and clamped to 0..1000; with no flight that day every value is {@code 500 + A}
 * ({@code SAFETY} 500).
 *
 * <p>Bonuses: linear, 0 at 500, {@code +max} at 1000, {@code −max} at 0 ({@link #effects}).
 */
public final class CharacteristicsRule {

    public static final int BASE = 500;
    public static final int MAX_VALUE = 1000;
    static final int WEEK_MINUTES = 10_080;
    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal DEFAULT_UTILISATION = new BigDecimal("0.8");

    private final CharacteristicBonusRules rules;

    public CharacteristicsRule(CharacteristicBonusRules rules) {
        this.rules = Preconditions.requireNonNull(rules, CharacteristicBonusRules.INVALID, "rules are required");
    }

    public CharacteristicBonusRules rules() {
        return rules;
    }

    /** @param allocated research points per characteristic (missing = 0) */
    public CharacteristicValues compute(List<FlightSample> flights, SpendingLevel level,
                                        Map<Characteristic, Integer> allocated) {
        Preconditions.requireNonNull(flights, CharacteristicValues.INVALID, "flights are required");
        Preconditions.requireNonNull(level, CharacteristicValues.INVALID, "level is required");
        Preconditions.requireNonNull(allocated, CharacteristicValues.INVALID, "allocated is required");
        List<FlightSample> flown = flights.stream().filter(f -> f.departures() > 0).toList();
        long seats = 0;
        for (FlightSample f : flown) {
            for (SeatClass c : SeatClass.values()) {
                seats += f.seatsFlown(c);
            }
        }
        EnumMap<Characteristic, Integer> values = new EnumMap<>(Characteristic.class);
        if (seats == 0) {
            for (Characteristic c : Characteristic.values()) {
                values.put(c, c == Characteristic.SAFETY ? BASE : clamp(BigDecimal.valueOf(BASE + points(allocated, c))));
            }
            return new CharacteristicValues(values);
        }
        BigDecimal l = BigDecimal.valueOf(level.value());
        BigDecimal halfL = l.divide(BigDecimal.valueOf(2), MC);

        // R: seat-weighted mean of fare / reference
        BigDecimal ratioSum = BigDecimal.ZERO;
        BigDecimal premiumUnits = BigDecimal.ZERO;
        BigDecimal cabinUnits = BigDecimal.ZERO;
        long economySeats = 0;
        BigDecimal utilisation = BigDecimal.ZERO;
        for (FlightSample f : flown) {
            for (SeatClass c : SeatClass.values()) {
                long s = f.seatsFlown(c);
                if (s > 0) {
                    ratioSum = ratioSum.add(BigDecimal.valueOf(s).multiply(BigDecimal.valueOf(f.fares().of(c)))
                            .divide(BigDecimal.valueOf(f.reference().of(c)), MC));
                }
            }
            premiumUnits = premiumUnits.add(BigDecimal.valueOf(
                    (2L * f.seats().business() + 3L * f.seats().first()) * f.departures()));
            cabinUnits = cabinUnits.add(BigDecimal.valueOf((long) f.cabinUnits() * f.departures()));
            economySeats += f.seatsFlown(SeatClass.ECONOMY);
            utilisation = utilisation.add(utilisation(f));
        }
        BigDecimal r = ratioSum.divide(BigDecimal.valueOf(seats), MC);
        BigDecimal p = cabinUnits.signum() == 0 ? BigDecimal.ZERO : premiumUnits.divide(cabinUnits, MC);
        BigDecimal u = utilisation.divide(BigDecimal.valueOf(flown.size()), MC);
        BigDecimal e = BigDecimal.valueOf(economySeats).divide(BigDecimal.valueOf(seats), MC);

        values.put(Characteristic.VALUE_FOR_MONEY, clamp(new BigDecimal("1.5").subtract(r).multiply(BigDecimal.valueOf(1000))
                .add(a(allocated, Characteristic.VALUE_FOR_MONEY))));
        values.put(Characteristic.COMFORT, clamp(p.multiply(BigDecimal.valueOf(2000)).add(halfL)
                .add(a(allocated, Characteristic.COMFORT))));
        values.put(Characteristic.RELIABILITY, clamp(BigDecimal.ONE.subtract(u).multiply(BigDecimal.valueOf(1000))
                .divide(new BigDecimal("0.4"), MC).add(halfL).add(a(allocated, Characteristic.RELIABILITY))));
        values.put(Characteristic.ONBOARD_EXPERIENCE, clamp(BigDecimal.valueOf(BASE).add(l)
                .add(a(allocated, Characteristic.ONBOARD_EXPERIENCE))));
        values.put(Characteristic.EXTRAS, clamp(e.multiply(BigDecimal.valueOf(1000)).subtract(BigDecimal.valueOf(BASE))
                .subtract(l).add(a(allocated, Characteristic.EXTRAS))));
        values.put(Characteristic.SAFETY, BASE);
        return new CharacteristicValues(values);
    }

    /** {@code min(1, departuresPerWeek × roundTripMinutes / 10,080)}, 0.8 without a round trip. */
    static BigDecimal utilisation(FlightSample f) {
        if (f.roundTripMinutes() == null) {
            return DEFAULT_UTILISATION;
        }
        BigDecimal u = BigDecimal.valueOf((long) f.departuresPerWeek() * f.roundTripMinutes())
                .divide(BigDecimal.valueOf(WEEK_MINUTES), MC);
        return u.min(BigDecimal.ONE);
    }

    /** The bonuses and the cost multiplier of a day with these values and spending level. */
    public DayEffects effects(CharacteristicValues values, SpendingLevel level) {
        Preconditions.requireNonNull(values, CharacteristicValues.INVALID, "values are required");
        return new DayEffects(
                bonusBp(values.of(Characteristic.VALUE_FOR_MONEY), rules.valueForMoneyBp()),
                bonusBp(values.of(Characteristic.COMFORT), rules.comfortBp()),
                bonusBp(values.of(Characteristic.RELIABILITY), rules.reliabilityBp()),
                bonusBp(values.of(Characteristic.ONBOARD_EXPERIENCE), rules.onboardBp()),
                extrasPerPassenger(values.of(Characteristic.EXTRAS), rules.extrasMax()),
                level, rules.shortHaulLimitKm());
    }

    /** Linear: 0 at 500, {@code +maxBp} at 1000, {@code −maxBp} at 0; rounded half up. */
    public static int bonusBp(int value, int maxBp) {
        return BigDecimal.valueOf((long) maxBp * (value - BASE)).divide(BigDecimal.valueOf(BASE), 0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    /** 0 at or below 500, linear to {@code max} at 1000; 2 decimals, rounded down. */
    public static BigDecimal extrasPerPassenger(int value, BigDecimal max) {
        if (value <= BASE) {
            return BigDecimal.ZERO.setScale(2);
        }
        return max.multiply(BigDecimal.valueOf(value - BASE)).divide(BigDecimal.valueOf(BASE), 2, RoundingMode.DOWN);
    }

    private static int points(Map<Characteristic, Integer> allocated, Characteristic c) {
        Integer v = allocated.get(c);
        return v == null ? 0 : Math.max(0, v);
    }

    private static BigDecimal a(Map<Characteristic, Integer> allocated, Characteristic c) {
        return BigDecimal.valueOf(points(allocated, c));
    }

    private static int clamp(BigDecimal value) {
        int v = value.setScale(0, RoundingMode.HALF_UP).intValueExact();
        return Math.max(0, Math.min(MAX_VALUE, v));
    }
}
