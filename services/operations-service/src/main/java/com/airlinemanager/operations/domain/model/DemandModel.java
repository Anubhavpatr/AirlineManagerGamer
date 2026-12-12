package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Demand and reference fares of an airport pair (ADR 0017; all numbers ours, {@code app.operations.*}).
 * Demand is a rate: passengers per game week, each way, per class. It is derived, never stored and
 * never drained.
 *
 * <ul>
 *   <li>distance factor {@code f(d)} = 1.0 up to {@code flatUntilKm}, then linear down to
 *       {@code floorFactor} at {@code floorAtKm}, and {@code floorFactor} beyond;</li>
 *   <li>base weekly demand at the reference fare: economy = {@code floor(perSizeProduct × fromSize ×
 *       toSize × f(d))}, business = {@code floor(economy × businessPercent / 100)}, first likewise;</li>
 *   <li>reference fare: economy = {@code round(fareBase + farePerKm × d)}, business and first =
 *       {@code round(multiplier × economy)} (half up);</li>
 *   <li>demand at fare {@code p}: {@code base × max(0, 2 − p / ref)}, so revenue {@code p × demand(p)}
 *       peaks at {@code p = ref};</li>
 *   <li>allowed fares: {@code ref / 2 ≤ p ≤ 2 × ref} ({@code operations.fare_out_of_range}).</li>
 * </ul>
 */
public final class DemandModel {

    public static final String INVALID = "operations.invalid_demand_model";
    private static final int DAYS_PER_WEEK = 7;

    private final long perSizeProduct;
    private final int businessPercent;
    private final int firstPercent;
    private final long flatUntilKm;
    private final long floorAtKm;
    private final BigDecimal floorFactor;
    private final BigDecimal fareBase;
    private final BigDecimal farePerKm;
    private final BigDecimal businessMultiplier;
    private final BigDecimal firstMultiplier;

    public DemandModel(long perSizeProduct, int businessPercent, int firstPercent, long flatUntilKm, long floorAtKm,
                       BigDecimal floorFactor, BigDecimal fareBase, BigDecimal farePerKm,
                       BigDecimal businessMultiplier, BigDecimal firstMultiplier) {
        Preconditions.require(perSizeProduct > 0, INVALID, "per-size-product must be positive");
        Preconditions.require(businessPercent >= 0 && businessPercent <= 100, INVALID, "business-percent is 0..100");
        Preconditions.require(firstPercent >= 0 && firstPercent <= 100, INVALID, "first-percent is 0..100");
        Preconditions.require(flatUntilKm >= 0 && floorAtKm > flatUntilKm, INVALID,
                "floor-at-km must be beyond flat-until-km");
        Preconditions.require(floorFactor != null && floorFactor.signum() > 0 && floorFactor.compareTo(BigDecimal.ONE) <= 0,
                INVALID, "floor-factor is in (0, 1]");
        Preconditions.require(fareBase != null && fareBase.signum() >= 0, INVALID, "fare base must not be negative");
        Preconditions.require(farePerKm != null && farePerKm.signum() >= 0, INVALID, "fare per km must not be negative");
        Preconditions.require(businessMultiplier != null && businessMultiplier.signum() > 0, INVALID,
                "business multiplier must be positive");
        Preconditions.require(firstMultiplier != null && firstMultiplier.signum() > 0, INVALID,
                "first multiplier must be positive");
        this.perSizeProduct = perSizeProduct;
        this.businessPercent = businessPercent;
        this.firstPercent = firstPercent;
        this.flatUntilKm = flatUntilKm;
        this.floorAtKm = floorAtKm;
        this.floorFactor = floorFactor;
        this.fareBase = fareBase;
        this.farePerKm = farePerKm;
        this.businessMultiplier = businessMultiplier;
        this.firstMultiplier = firstMultiplier;
    }

    /** The brief's defaults (round 7, section B). */
    public static DemandModel defaults() {
        return new DemandModel(60, 12, 3, 1500, 8000, new BigDecimal("0.6"), new BigDecimal("40"),
                new BigDecimal("0.09"), new BigDecimal("2.6"), new BigDecimal("4.5"));
    }

    /** {@code f(d)} to 6 decimals (exact for the defaults at the boundaries). */
    public BigDecimal distanceFactor(long distanceKm) {
        return distanceFactorNumerator(distanceKm).divide(BigDecimal.valueOf(floorAtKm - flatUntilKm), 6,
                RoundingMode.DOWN);
    }

    /** {@code f(d) × (floorAtKm − flatUntilKm)}, exact. */
    private BigDecimal distanceFactorNumerator(long distanceKm) {
        BigDecimal span = BigDecimal.valueOf(floorAtKm - flatUntilKm);
        if (distanceKm <= flatUntilKm) {
            return span;
        }
        if (distanceKm >= floorAtKm) {
            return floorFactor.multiply(span);
        }
        BigDecimal drop = BigDecimal.ONE.subtract(floorFactor).multiply(BigDecimal.valueOf(distanceKm - flatUntilKm));
        return span.subtract(drop);
    }

    /** Base weekly demand each way at the reference fares. Two size-10 airports 1,000 km apart: 6,000 / 720 / 180. */
    public PerClass<Long> baseWeeklyDemand(MarketTerms terms) {
        Preconditions.requireNonNull(terms, INVALID, "terms are required");
        BigDecimal product = BigDecimal.valueOf(perSizeProduct * terms.fromSize().value() * terms.toSize().value());
        long economy = product.multiply(distanceFactorNumerator(terms.distanceKm()))
                .divide(BigDecimal.valueOf(floorAtKm - flatUntilKm), 0, RoundingMode.DOWN).longValueExact();
        return new PerClass<>(economy, economy * businessPercent / 100, economy * firstPercent / 100);
    }

    /** Reference ("ideal") fares: the fares at which revenue, if all demand is carried, is highest. */
    public Fares referenceFares(long distanceKm) {
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        long economy = Math.max(1, fareBase.add(farePerKm.multiply(BigDecimal.valueOf(distanceKm)))
                .setScale(0, RoundingMode.HALF_UP).longValueExact());
        BigDecimal e = BigDecimal.valueOf(economy);
        return new Fares(economy, Math.max(1, businessMultiplier.multiply(e).setScale(0, RoundingMode.HALF_UP).longValueExact()),
                Math.max(1, firstMultiplier.multiply(e).setScale(0, RoundingMode.HALF_UP).longValueExact()));
    }

    /** Weekly demand each way at {@code fare}: {@code floor(base × max(0, 2 − fare / ref))}. */
    public static long weeklyDemandAt(long base, long referenceFare, long fare) {
        requireCurve(base, referenceFare, fare);
        long headroom = 2 * referenceFare - fare;
        return headroom <= 0 ? 0 : Math.multiplyExact(base, headroom) / referenceFare;
    }

    /** Daily demand each way at {@code fare}: {@code floor(base × max(0, 2 − fare / ref) / 7)}, exact. */
    public static long dailyDemandAt(long base, long referenceFare, long fare) {
        requireCurve(base, referenceFare, fare);
        long headroom = 2 * referenceFare - fare;
        return headroom <= 0 ? 0 : Math.multiplyExact(base, headroom) / (DAYS_PER_WEEK * referenceFare);
    }

    /**
     * Weekly turnover each way if every passenger who wants to fly at {@code fare} is carried:
     * {@code fare × base × max(0, 2 − fare / ref)}, to 4 decimals (rounded down). Highest at the reference fare.
     */
    public static BigDecimal weeklyTurnoverAt(long base, long referenceFare, long fare) {
        requireCurve(base, referenceFare, fare);
        long headroom = 2 * referenceFare - fare;
        if (headroom <= 0) {
            return BigDecimal.ZERO.setScale(4);
        }
        return BigDecimal.valueOf(fare).multiply(BigDecimal.valueOf(base)).multiply(BigDecimal.valueOf(headroom))
                .divide(BigDecimal.valueOf(referenceFare), 4, RoundingMode.DOWN);
    }

    /** @throws FareOutOfRangeException if a fare is below half or above twice its reference fare */
    public static void requireWithinBounds(Fares fares, Fares reference) {
        Preconditions.requireNonNull(fares, Fares.INVALID, "Fares are required");
        for (SeatClass seatClass : SeatClass.values()) {
            long fare = fares.of(seatClass);
            long ref = reference.of(seatClass);
            if (2 * fare < ref || fare > 2 * ref) {
                throw new FareOutOfRangeException("The " + seatClass.name().toLowerCase(java.util.Locale.ROOT)
                        + " fare must be between " + minimumFare(ref) + " and " + 2 * ref + ", got " + fare);
            }
        }
    }

    /** Lowest allowed fare for a reference fare: {@code ceil(ref / 2)}. */
    public static long minimumFare(long referenceFare) {
        return (referenceFare + 1) / 2;
    }

    private static void requireCurve(long base, long referenceFare, long fare) {
        Preconditions.require(base >= 0, INVALID, "base demand must not be negative");
        Preconditions.require(referenceFare > 0, INVALID, "the reference fare must be positive");
        Preconditions.require(fare > 0, Fares.INVALID, "the fare must be positive");
    }
}
