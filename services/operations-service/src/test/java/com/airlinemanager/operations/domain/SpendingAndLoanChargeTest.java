package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException;
import com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException;
import com.airlinemanager.operations.domain.model.AircraftFlights;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.LoanChargeStatus;
import com.airlinemanager.operations.domain.model.PerClass;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.SeatClass;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief: the spending level (B3), loan charges and the structural profit (B1), the effects in a route day. */
class SpendingAndLoanChargeTest {

    static final Instant MONDAY_10 = Instant.parse("2026-12-14T10:00:00Z");
    static final Duration DAY = Duration.ofDays(1);

    // --- spending level -------------------------------------------------------------------------------

    @Test
    void theLevelIsMinusToPlusFiveHundred() {
        assertThat(new SpendingLevel(-500).costMultiplier()).isEqualByComparingTo("0.95");
        assertThat(new SpendingLevel(500).costMultiplier()).isEqualByComparingTo("1.05");
        assertThat(new SpendingLevel(-100).costPercent()).isEqualByComparingTo("-1.00");
        assertThatThrownBy(() -> new SpendingLevel(501)).isInstanceOfSatisfying(SpendingOutOfRangeException.class,
                e -> assertThat(e.code()).isEqualTo("operations.spending_out_of_range"));
        assertThatThrownBy(() -> new SpendingLevel(-501)).isInstanceOf(SpendingOutOfRangeException.class);
    }

    @Test
    void aChangeAppliesFromTheNextGameDayAndTheNextOneWaitsAGameDay() {
        SpendingChange first = SpendingChange.decide(PLAYER, Optional.empty(), new SpendingLevel(-100), MONDAY_10, DAY);
        assertThat(first.effectiveFrom()).isEqualTo(MONDAY.plusDays(1));
        assertThat(SpendingChange.changeableAt(Optional.of(first), DAY, MONDAY_10)).contains(MONDAY_10.plus(DAY));
        assertThatThrownBy(() -> SpendingChange.decide(PLAYER, Optional.of(first), new SpendingLevel(50),
                MONDAY_10.plus(DAY).minusSeconds(1), DAY))
                .isInstanceOfSatisfying(SpendingChangeCooldownException.class,
                        e -> assertThat(e.changeableAt()).isEqualTo(MONDAY_10.plus(DAY)));
        SpendingChange second = SpendingChange.decide(PLAYER, Optional.of(first), new SpendingLevel(50),
                MONDAY_10.plus(DAY), DAY);
        assertThat(second.effectiveFrom()).isEqualTo(MONDAY.plusDays(2));
        assertThat(SpendingChange.changeableAt(Optional.of(second), DAY, MONDAY_10.plus(DAY.multipliedBy(2)))).isEmpty();
    }

    // --- effects in a route day ---------------------------------------------------------------------------

    static List<AircraftFlights> bigEconomyCabin() {
        return List.of(new AircraftFlights(AIRCRAFT, new Seats(2000, 0, 0), 2000, 800, 1000, 1));
    }

    @Test
    void theCostMultiplierAppliesToTheExactSumBeforeTheRounding() {
        Fares reference = DEMAND.referenceFares(1000);
        RouteDayCalculator.RouteDay neutral = CALCULATOR.compute(TERMS, reference, bigEconomyCabin());
        RouteDayCalculator.RouteDay cheaper = CALCULATOR.compute(TERMS, reference, bigEconomyCabin(),
                DayEffects.spendingOnly(new SpendingLevel(-333)));
        assertThat(cheaper.exactCosts()).isEqualByComparingTo(neutral.exactCosts().multiply(new BigDecimal("0.9667")));
        assertThat(cheaper.costs()).isEqualTo(neutral.exactCosts().multiply(new BigDecimal("0.9667"))
                .setScale(0, java.math.RoundingMode.HALF_DOWN).longValueExact());
        assertThat(cheaper.revenue()).isEqualTo(neutral.revenue());
    }

    @Test
    void aDemandBonusRaisesTheWeeklyBaseAndExtrasAddRevenuePerPassenger() {
        Fares reference = DEMAND.referenceFares(1000);
        DayEffects bonus = new DayEffects(800, 0, 0, 0, new BigDecimal("2.00"), SpendingLevel.NEUTRAL, 3000);
        RouteDayCalculator.RouteDay neutral = CALCULATOR.compute(TERMS, reference, bigEconomyCabin());
        RouteDayCalculator.RouteDay boosted = CALCULATOR.compute(TERMS, reference, bigEconomyCabin(), bonus);
        assertThat(neutral.classes().get(SeatClass.ECONOMY).demand()).isEqualTo(857); // 6,000 / 7
        assertThat(boosted.classes().get(SeatClass.ECONOMY).demand()).isEqualTo(925); // 6,480 / 7
        assertThat(boosted.revenue()).isEqualTo(2 * 925 * reference.economy() + 2 * 925 * 2);
    }

    @Test
    void revenueStillPeaksAtTheReferenceFareWithABonus() {
        DayEffects bonus = new DayEffects(800, 1000, 500, 800, BigDecimal.ZERO.setScale(2), SpendingLevel.NEUTRAL, 3000);
        PerClass<Long> base = DEMAND.baseWeeklyDemand(TERMS);
        Fares reference = DEMAND.referenceFares(TERMS.distanceKm());
        for (SeatClass c : SeatClass.values()) {
            long boosted = bonus.boostedWeeklyDemand(base.get(c), c, TERMS.distanceKm());
            long ref = reference.of(c);
            BigDecimal peak = DemandModel.weeklyTurnoverAt(boosted, ref, ref);
            for (long fare = DemandModel.minimumFare(ref); fare <= 2 * ref; fare++) {
                assertThat(DemandModel.weeklyTurnoverAt(boosted, ref, fare)).isLessThanOrEqualTo(peak);
            }
        }
    }

    // --- loan charges and the structural profit ------------------------------------------------------------

    static LoanCharge loan(long weekly, LoanChargeStatus status) {
        return new LoanCharge(UUID.randomUUID(), PLAYER, weekly, status, NOW);
    }

    @Test
    void dailyChargesAreOneSeventhOfTheChargedWeeklyPaymentsRoundedDown() {
        assertThat(LoanCharge.dailyCharges(List.of())).isZero();
        assertThat(LoanCharge.dailyCharges(List.of(loan(12_708, LoanChargeStatus.ACTIVE)))).isEqualTo(1_815);
        assertThat(LoanCharge.dailyCharges(List.of(loan(12_708, LoanChargeStatus.ACTIVE),
                loan(7_000, LoanChargeStatus.DEFAULTED), loan(5_000, LoanChargeStatus.CLOSED)))).isEqualTo(2_815);
        assertThat(LoanCharge.dailyCharges(List.of(loan(6, LoanChargeStatus.ACTIVE)))).isZero();
    }

    @Test
    void theReplicaFollowsTermsAndClosingAndNeverReopens() {
        UUID id = UUID.randomUUID();
        LoanCharge disbursed = LoanCharge.first(id, PLAYER, LoanCharge.LoanEvent.DISBURSED, 12_708L, NOW);
        assertThat(disbursed.status()).isEqualTo(LoanChargeStatus.ACTIVE);
        LoanCharge changed = disbursed.apply(LoanCharge.LoanEvent.TERMS_CHANGED, 7_500L, NOW.plusSeconds(60));
        assertThat(changed.weeklyPayment()).isEqualTo(7_500);
        assertThat(changed.apply(LoanCharge.LoanEvent.TERMS_CHANGED, 9_000L, NOW.plusSeconds(30))).isEqualTo(changed);
        assertThat(changed.apply(LoanCharge.LoanEvent.DISBURSED, 1L, NOW.plusSeconds(90))).isEqualTo(changed);
        LoanCharge defaulted = changed.apply(LoanCharge.LoanEvent.DEFAULTED, null, NOW.plusSeconds(120));
        assertThat(defaulted.status()).isEqualTo(LoanChargeStatus.DEFAULTED);
        assertThat(defaulted.isCharged()).isTrue();
        LoanCharge closed = defaulted.apply(LoanCharge.LoanEvent.REPAID, null, NOW.plusSeconds(180));
        assertThat(closed.isCharged()).isFalse();
        assertThat(closed.apply(LoanCharge.LoanEvent.TERMS_CHANGED, 1_000L, NOW.plusSeconds(240))).isEqualTo(closed);
        assertThat(closed.apply(LoanCharge.LoanEvent.DEFAULTED, null, NOW.plusSeconds(240))).isEqualTo(closed);
        assertThat(LoanCharge.first(id, PLAYER, LoanCharge.LoanEvent.REPAID, null, NOW).isCharged()).isFalse();
    }

    /** Round 10 (B1): {@code structuralProfit = revenue − costs − loanCharges − payroll}; money unchanged. */
    @Test
    void theStructuralProfitSubtractsThePayrollToo() {
        DailyResult settled = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26_000, 9_200)),
                0, 1_815, 3_840, NOW);
        assertThat(settled.profit()).isEqualTo(16_800);
        assertThat(settled.netAmount()).isEqualTo(16_800);
        assertThat(settled.payroll()).isEqualTo(3_840);
        assertThat(settled.structuralProfit()).isEqualTo(11_145);
        assertThat(DailyResult.restore(PLAYER, MONDAY, settled.lines(), 0, 1_815, 3_840, settled.status(), NOW,
                settled.resolvedAt().orElse(null)).structuralProfit()).isEqualTo(11_145);
        assertThatThrownBy(() -> DailyResult.settle(PLAYER, MONDAY, List.of(), 0, 0, -1, NOW))
                .hasMessageContaining("payroll");

        DailyResult idle = DailyResult.settle(PLAYER, MONDAY, List.of(), 0, 1_000, 500, NOW);
        assertThat(idle.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultSettled.class, e -> {
            assertThat(e.payroll()).isEqualTo(500);
            assertThat(e.structuralProfit()).isEqualTo(-1_500);
            assertThat(e.profit()).isZero();
        });

        DailyResult loss = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 10, 1_000, 5_000)), 0, 300,
                200, NOW);
        loss.pullDomainEvents();
        loss.rejectDebit(loss.requestId(), "wallet.insufficient_funds", NOW);
        assertThat(loss.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultUnpaid.class, e -> {
            assertThat(e.amount()).isEqualTo(4_000); // the payroll is not part of the money moved
            assertThat(e.payroll()).isEqualTo(200);
            assertThat(e.structuralProfit()).isEqualTo(-4_500);
        });
    }

    @Test
    void aPayrollRateKeepsTheNewerChange() {
        Instant t = NOW;
        com.airlinemanager.operations.domain.model.PayrollRate rate =
                new com.airlinemanager.operations.domain.model.PayrollRate(PLAYER, 3_840, t);
        assertThat(rate.apply(100, t.minusSeconds(1))).isSameAs(rate);
        assertThat(rate.apply(100, t)).isSameAs(rate);
        assertThat(rate.apply(100, t.plusSeconds(1)).dailyPayroll()).isEqualTo(100);
        assertThat(com.airlinemanager.operations.domain.model.PayrollRate.dailyPayroll(java.util.Optional.empty()))
                .isZero();
        assertThatThrownBy(() -> new com.airlinemanager.operations.domain.model.PayrollRate(PLAYER, -1, t))
                .hasMessageContaining("dailyPayroll");
    }

    @Test
    void theStructuralProfitSubtractsTheStoredLoanCharges() {
        DailyResult settled = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26_000, 9_200)),
                0, 1_815, NOW);
        assertThat(settled.profit()).isEqualTo(16_800);
        assertThat(settled.netAmount()).isEqualTo(16_800); // money unchanged: loan charges are accounting only
        assertThat(settled.structuralProfit()).isEqualTo(14_985);
        assertThatThrownBy(() -> DailyResult.settle(PLAYER, MONDAY, List.of(), 0, -1, NOW))
                .hasMessageContaining("loanCharges");

        DailyResult idle = DailyResult.settle(PLAYER, MONDAY, List.of(), 0, 1_000, NOW);
        assertThat(idle.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultSettled.class, e -> {
            assertThat(e.loanCharges()).isEqualTo(1_000);
            assertThat(e.structuralProfit()).isEqualTo(-1_000);
            assertThat(e.profit()).isZero();
        });

        DailyResult loss = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 10, 1_000, 5_000)), 0, 300,
                NOW);
        loss.pullDomainEvents();
        loss.rejectDebit(loss.requestId(), "wallet.insufficient_funds", NOW);
        assertThat(loss.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultUnpaid.class, e -> {
            assertThat(e.amount()).isEqualTo(4_000);
            assertThat(e.profit()).isEqualTo(-4_000);
            assertThat(e.revenue()).isEqualTo(1_000);
            assertThat(e.costs()).isEqualTo(5_000);
            assertThat(e.loanCharges()).isEqualTo(300);
            assertThat(e.structuralProfit()).isEqualTo(-4_300);
        });
    }
}
