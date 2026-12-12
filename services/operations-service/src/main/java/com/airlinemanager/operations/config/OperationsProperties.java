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
                                   Duration studyTimeoutInterval, String worldUrl) {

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
