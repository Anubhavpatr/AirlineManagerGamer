package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketTerms;
import com.airlinemanager.operations.domain.model.PerClass;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DemandModelTest {

    @ParameterizedTest
    @CsvSource({"0, 1.000000", "1000, 1.000000", "1500, 1.000000", "4750, 0.800000", "8000, 0.600000",
            "15000, 0.600000"})
    void distanceFactorIsFlatThenFallsLinearlyToTheFloor(long km, String factor) {
        assertThat(DEMAND.distanceFactor(km)).isEqualByComparingTo(new BigDecimal(factor));
    }

    @Test
    void baseWeeklyDemandOfTheBriefsExample() {
        assertThat(DEMAND.baseWeeklyDemand(TERMS)).isEqualTo(new PerClass<>(6000L, 720L, 180L));
    }

    @Test
    void baseWeeklyDemandAtTheFloorAndForSmallAirports() {
        MarketTerms far = new MarketTerms(9000, new MarketSize(5), new MarketSize(5));
        assertThat(DEMAND.baseWeeklyDemand(far)).isEqualTo(new PerClass<>(900L, 108L, 27L));
        MarketTerms tiny = new MarketTerms(100, new MarketSize(1), new MarketSize(1));
        assertThat(DEMAND.baseWeeklyDemand(tiny)).isEqualTo(new PerClass<>(60L, 7L, 1L));
    }

    @Test
    void referenceFaresGrowWithDistanceAndDeriveFromTheRoundedEconomyFare() {
        assertThat(DEMAND.referenceFares(1000)).isEqualTo(new Fares(130, 338, 585));
        assertThat(DEMAND.referenceFares(0)).isEqualTo(new Fares(40, 104, 180));
        // 40 + 0.09 × 5 = 40.45 → 40
        assertThat(DEMAND.referenceFares(5).economy()).isEqualTo(40);
        // 40 + 0.09 × 50 = 44.5 → 45 (half up)
        assertThat(DEMAND.referenceFares(50).economy()).isEqualTo(45);
    }

    @Test
    void demandFallsLinearlyFromTwiceTheBaseAtZeroToNothingAtTwiceTheReferenceFare() {
        assertThat(DemandModel.weeklyDemandAt(6000, 130, 130)).isEqualTo(6000);
        assertThat(DemandModel.weeklyDemandAt(6000, 130, 65)).isEqualTo(9000);
        assertThat(DemandModel.weeklyDemandAt(6000, 130, 260)).isZero();
        assertThat(DemandModel.weeklyDemandAt(6000, 130, 400)).isZero();
        assertThat(DemandModel.dailyDemandAt(6000, 130, 130)).isEqualTo(857);
        assertThat(DemandModel.dailyDemandAt(6000, 130, 260)).isZero();
        assertThat(DemandModel.dailyDemandAt(6000, 130, 230)).isEqualTo(197);
    }

    /** Property: for any base and reference fare, turnover peaks exactly at the reference fare. */
    @RepeatedTest(20)
    void revenuePeaksAtTheReferenceFare() {
        long seed = ThreadLocalRandom.current().nextLong();
        Random random = new Random(seed);
        long base = 1 + random.nextInt(100_000);
        long ref = 1 + random.nextInt(5_000);
        BigDecimal atReference = DemandModel.weeklyTurnoverAt(base, ref, ref);
        assertThat(atReference).as("seed %d", seed).isEqualByComparingTo(BigDecimal.valueOf(base * ref));
        for (int i = 0; i < 200; i++) {
            long fare = 1 + random.nextLong(3 * ref);
            if (fare == ref) {
                continue;
            }
            assertThat(DemandModel.weeklyTurnoverAt(base, ref, fare)).as("seed %d base %d ref %d fare %d", seed,
                    base, ref, fare).isLessThan(atReference);
            // the integer passengers too
            assertThat(fare * DemandModel.weeklyDemandAt(base, ref, fare)).isLessThan(base * ref);
        }
    }

    @Test
    void faresAreAllowedFromHalfToTwiceTheReference() {
        Fares reference = new Fares(130, 338, 585);
        assertThatCode(() -> DemandModel.requireWithinBounds(new Fares(65, 169, 293), reference)).doesNotThrowAnyException();
        assertThatCode(() -> DemandModel.requireWithinBounds(new Fares(260, 676, 1170), reference)).doesNotThrowAnyException();
        assertThatThrownBy(() -> DemandModel.requireWithinBounds(new Fares(64, 338, 585), reference))
                .isInstanceOf(FareOutOfRangeException.class)
                .hasFieldOrPropertyWithValue("code", "operations.fare_out_of_range");
        assertThatThrownBy(() -> DemandModel.requireWithinBounds(new Fares(130, 677, 585), reference))
                .isInstanceOf(FareOutOfRangeException.class);
        assertThatThrownBy(() -> DemandModel.requireWithinBounds(new Fares(130, 338, 292), reference))
                .isInstanceOf(FareOutOfRangeException.class);
        assertThat(DemandModel.minimumFare(131)).isEqualTo(66);
    }

    @Test
    void rejectsNonsenseTunables() {
        assertThatThrownBy(() -> new DemandModel(0, 12, 3, 1500, 8000, new BigDecimal("0.6"), BigDecimal.TEN,
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new DemandModel(60, 12, 3, 8000, 1500, new BigDecimal("0.6"), BigDecimal.TEN,
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new DemandModel(60, 12, 3, 1500, 8000, BigDecimal.ZERO, BigDecimal.TEN,
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)).isInstanceOf(InvariantViolationException.class);
    }
}
