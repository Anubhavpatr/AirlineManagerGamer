package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.model.AircraftFlights;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.DemandPenaltyChange;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.SeatClass;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 13 brief U-d (ADR 0045): the passenger demand penalty of the cargo services. */
class DemandPenaltyTest {

    @Test
    void thePenaltyIsAFlooredFactorOnTheWeeklyDemandOfEveryClass() {
        DayEffects penalised = DayEffects.NEUTRAL.withDemandPenalty(400);
        for (SeatClass c : SeatClass.values()) {
            assertThat(penalised.boostedWeeklyDemand(6_000, c, 1_000)).isEqualTo(5_760);
            assertThat(penalised.boostedWeeklyDemand(99, c, 1_000)).as("floor(95.04)").isEqualTo(95);
            assertThat(penalised.boostedWeeklyDemand(1, c, 1_000)).isZero();
            assertThat(DayEffects.NEUTRAL.withDemandPenalty(0).boostedWeeklyDemand(99, c, 1_000)).isEqualTo(99);
        }
    }

    @Test
    void itAppliesAfterTheBonus() {
        DayEffects bonus = new DayEffects(800, 0, 0, 0, BigDecimal.ZERO.setScale(2), SpendingLevel.NEUTRAL, 3_000);
        assertThat(bonus.withDemandPenalty(250).boostedWeeklyDemand(6_000, SeatClass.ECONOMY, 1_000))
                .isEqualTo(6_480 * 9_750 / 10_000);
    }

    @Test
    void theRouteDayLosesPassengersBeforeFaresAndCapacity() {
        var reference = DEMAND.referenceFares(1_000);
        var flights = List.of(new AircraftFlights(AIRCRAFT, new Seats(2000, 0, 0), 2000, 800, 1000, 1));
        RouteDayCalculator.RouteDay day = CALCULATOR.compute(TERMS, reference, flights,
                DayEffects.NEUTRAL.withDemandPenalty(400));
        assertThat(day.classes().get(SeatClass.ECONOMY).demand()).isEqualTo(822); // floor(5,760 / 7)
        assertThat(day.revenue()).isEqualTo(2 * 822 * reference.economy());
    }

    @Test
    void itAppliesFromTheNextGameDayAndOnlyANewerChangeReplacesARow() {
        assertThat(DemandPenaltyChange.effectiveFrom(Instant.parse("2026-12-14T00:00:00Z")))
                .isEqualTo(MONDAY.plusDays(1));
        assertThat(DemandPenaltyChange.effectiveFrom(Instant.parse("2026-12-14T23:59:59Z")))
                .isEqualTo(MONDAY.plusDays(1));
        Instant t = Instant.parse("2026-12-14T10:00:00Z");
        DemandPenaltyChange row = new DemandPenaltyChange(PLAYER, MONDAY, 100, t);
        assertThat(row.isReplacedBy(new DemandPenaltyChange(PLAYER, MONDAY, 0, t.plusMillis(1)))).isTrue();
        assertThat(row.isReplacedBy(new DemandPenaltyChange(PLAYER, MONDAY, 0, t))).isFalse();
    }

    @Test
    void itIsZeroToFourHundredBasisPoints() {
        for (int bp : new int[]{-1, 401}) {
            assertThatThrownBy(() -> new DemandPenaltyChange(PLAYER, MONDAY, bp, Instant.EPOCH))
                    .hasFieldOrPropertyWithValue("code", DemandPenaltyChange.INVALID);
            assertThatThrownBy(() -> DayEffects.NEUTRAL.withDemandPenalty(bp))
                    .hasFieldOrPropertyWithValue("code", DemandPenaltyChange.INVALID);
        }
    }
}
