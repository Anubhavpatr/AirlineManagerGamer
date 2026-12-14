package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.ForecastKind;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 12 part 2 (brief M-c): the forecast columns for ACTUAL and ESTIMATE. */
class ForecastDayTest {

    @Test
    void anActualDayIsTheDailyResult() {
        DailyResult r = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26_000, 9_200)), 500,
                1_815, 1_200, NOW);
        ForecastDay d = ForecastDay.actual(r);
        assertThat(d.kind()).isEqualTo(ForecastKind.ACTUAL);
        assertThat(d.gameDay()).isEqualTo(MONDAY);
        assertThat(d.turnover()).isEqualTo(26_000);
        assertThat(d.flightCosts()).isEqualTo(9_200);
        assertThat(d.loanCharges()).isEqualTo(1_815);
        assertThat(d.payroll()).isEqualTo(1_200);
        assertThat(d.structuralProfit()).isEqualTo(r.structuralProfit()).isEqualTo(13_785);
    }

    @Test
    void anEstimateSumsTheRouteLines() {
        ForecastDay d = ForecastDay.estimate(MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26_000, 9_200),
                new RouteDayLine(OTHER_ROUTE, 10, 1_000, 4_000)), 1_815, 1_200);
        assertThat(d.kind()).isEqualTo(ForecastKind.ESTIMATE);
        assertThat(d.turnover()).isEqualTo(27_000);
        assertThat(d.flightCosts()).isEqualTo(13_200);
        assertThat(d.structuralProfit()).isEqualTo(27_000 - 13_200 - 1_815 - 1_200);
        assertThat(ForecastDay.estimate(MONDAY, List.of(), 100, 50).structuralProfit()).isEqualTo(-150);
    }

    @Test
    void theFourDaysAndNoGameDay() {
        assertThat(StructuralForecast.daysOf(MONDAY)).containsExactly(MONDAY.minusDays(1), MONDAY, MONDAY.plusDays(1),
                MONDAY.plusDays(8));
        assertThat(StructuralForecast.none().days()).isEmpty();
        assertThatThrownBy(() -> new StructuralForecast(null, List.of(ForecastDay.estimate(MONDAY, List.of(), 0, 0))))
                .isInstanceOf(InvariantViolationException.class);
    }
}
