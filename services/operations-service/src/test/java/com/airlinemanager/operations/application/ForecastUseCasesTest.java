package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.service.GetForecastService;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.ForecastKind;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.domain.model.Seats;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 12 part 2 (brief M-c): the structural forecast against the in-memory harness. The route flies Monday and
 * Wednesday at 10:00 (game time, speed 1).
 */
class ForecastUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();
    private final GetForecastService forecast = new GetForecastService(h.dayCharacteristics, h.daySettlement,
            h.results, h.loanCharges, h.payrollRates, h.clocks, h.clock);

    private void flyingFromMonday() {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9)); // Monday 09:00
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
    }

    @Test
    void fourDaysTodayMinusOneToTodayPlusEight() {
        flyingFromMonday();
        StructuralForecast f = forecast.forecast(PLAYER);
        assertThat(f.gameDay()).isEqualTo(MONDAY);
        assertThat(f.days()).extracting(ForecastDay::gameDay).containsExactly(MONDAY.minusDays(1), MONDAY,
                MONDAY.plusDays(1), MONDAY.plusDays(8));
        assertThat(f.days()).extracting(ForecastDay::kind).containsOnly(ForecastKind.ESTIMATE);
        assertThat(f.days().get(0).turnover()).isZero(); // Sunday: nothing assigned yet
        assertThat(f.days().get(1).turnover()).isPositive(); // Monday 10:00 departs
        assertThat(f.days().get(2).turnover()).isZero(); // Tuesday: no departure
        assertThat(f.days().get(3).turnover()).isZero(); // Tuesday next week
    }

    @Test
    void todaysEstimateIsWhatTheSettlementPaysAndYesterdayBecomesActual() {
        flyingFromMonday();
        ForecastDay mondayEstimate = forecast.forecast(PLAYER).days().get(1);

        h.advance(Duration.ofHours(16)); // Tuesday 01:00
        h.settleAll(PLAYER);
        DailyResult monday = h.results.on(PLAYER, MONDAY).orElseThrow();
        StructuralForecast f = forecast.forecast(PLAYER);

        ForecastDay yesterday = f.days().get(0);
        assertThat(yesterday.kind()).isEqualTo(ForecastKind.ACTUAL);
        assertThat(yesterday.turnover()).isEqualTo(monday.revenue());
        assertThat(yesterday.flightCosts()).isEqualTo(monday.costs());
        assertThat(yesterday.structuralProfit()).isEqualTo(monday.structuralProfit());
        assertThat(mondayEstimate.turnover()).isEqualTo(monday.revenue());
        assertThat(mondayEstimate.flightCosts()).isEqualTo(monday.costs());
        // Wednesday (today + 1 is Tuesday; today + 8 is next Wednesday): the same weekday, the same estimate
        assertThat(f.days()).extracting(ForecastDay::gameDay).containsExactly(MONDAY, MONDAY.plusDays(1),
                MONDAY.plusDays(2), MONDAY.plusDays(9));
        assertThat(f.days().get(3).turnover()).isEqualTo(monday.revenue());
        assertThat(f.days().get(3).flightCosts()).isEqualTo(monday.costs());
    }

    @Test
    void loanChargesAndPayrollComeFromTodaysReplicas() {
        flyingFromMonday();
        LoanCharge loan = LoanCharge.first(UUID.randomUUID(), PLAYER, LoanCharge.LoanEvent.DISBURSED, 7_000L,
                h.clock.instant());
        h.loanCharges.insertIfAbsent(loan);
        h.payrollRates.insertIfAbsent(new PayrollRate(PLAYER, 1_200, h.clock.instant()));
        long daily = LoanCharge.dailyCharges(List.of(loan));

        for (ForecastDay day : forecast.forecast(PLAYER).days()) {
            assertThat(day.loanCharges()).isEqualTo(daily);
            assertThat(day.payroll()).isEqualTo(1_200);
            assertThat(day.structuralProfit())
                    .isEqualTo(day.turnover() - day.flightCosts() - day.loanCharges() - day.payroll());
        }
        assertThat(forecast.forecast(PLAYER).days().get(2).structuralProfit()).isEqualTo(-daily - 1_200);
    }

    @Test
    void noGameDayBeforeTheWorldStarts() {
        h.clocks.clock = null;
        StructuralForecast f = forecast.forecast(PLAYER);
        assertThat(f.gameDay()).isNull();
        assertThat(f.days()).isEmpty();
    }
}
