package com.airlinemanager.operations.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * {@code app.operations.*} (ADR 0017). Every game-design number lives here; the domain objects built
 * from them reject bad values, so the service fails at startup.
 */
@ConfigurationProperties(prefix = "app.operations")
public record OperationsProperties(Demand demand, FareRule fares, Costs costs, Duration fareChangeCooldown,
                                   Duration settlementInterval, int settlementCatchUpDays, Studies studies,
                                   Duration studyTimeoutInterval, String worldUrl, Characteristics characteristics,
                                   Duration spendingChangeCooldown, Duration serviceChangeCooldown) {

    /** Round 9 (B3): one game day between two spending level changes unless configured. */
    public Duration spendingCooldown() {
        return spendingChangeCooldown == null ? Duration.ofDays(1) : spendingChangeCooldown;
    }

    /** Round 11 (S-b): one game day between two changes of one service unless configured. */
    public Duration serviceCooldown() {
        return serviceChangeCooldown == null ? Duration.ofDays(1) : serviceChangeCooldown;
    }

    /** Round 9 (B4): the brief's bonus sizes unless configured. */
    public Characteristics characteristicsOrDefaults() {
        return characteristics == null ? new Characteristics(8, 10, 5, 8, new BigDecimal("4"), 3000) : characteristics;
    }

    /**
     * Bonus sizes of the characteristics (round 9 brief, B4; ours): demand bonuses in percent at a value of 1000,
     * extra revenue per passenger and leg at 1000, and the short-haul limit.
     */
    public record Characteristics(int valueForMoneyPercent, int comfortPercent, int reliabilityPercent,
                                  int onboardPercent, BigDecimal extrasMax, long shortHaulLimitKm) {
    }

    /** Base weekly demand and the distance factor. */
    public record Demand(long perSizeProduct, int businessPercent, int firstPercent, long flatUntilKm, long floorAtKm,
                         BigDecimal floorFactor) {
    }

    /** Reference fares. */
    public record FareRule(BigDecimal base, BigDecimal perKm, BigDecimal businessMultiplier,
                           BigDecimal firstMultiplier) {
    }

    /** Running costs. */
    public record Costs(long flightHourPerCabinUnit, long departureFee, long handlingPerPassenger) {
    }

    /** Study fees and the payment timeout (real time). */
    public record Studies(long simulationFee, long auditFeePerStar, Duration paymentTimeout) {
    }
}
