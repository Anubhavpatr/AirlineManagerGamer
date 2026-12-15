package com.airlinemanager.operations.domain.forecast;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.RouteDayLine;

import java.time.LocalDate;
import java.util.List;

/**
 * One day of the structural forecast by column (brief M-c; source: a forecast by column, indicative; ours: only the
 * structural columns). Whole CASH. {@code structuralProfit = turnover − flightCosts − loanCharges − payroll}, the
 * figure a market loan's forecast is judged against.
 */
public record ForecastDay(LocalDate gameDay, ForecastKind kind, long turnover, long flightCosts, long loanCharges,
                          long payroll) {

    public static final String INVALID = "operations.invalid_forecast_day";

    public ForecastDay {
        Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        Preconditions.requireNonNull(kind, INVALID, "kind is required");
        Preconditions.require(turnover >= 0 && flightCosts >= 0 && loanCharges >= 0 && payroll >= 0, INVALID,
                "the columns are never negative");
    }

    /** A settled day: the daily result's revenue, costs, loan charges and payroll. */
    public static ForecastDay actual(DailyResult result) {
        Preconditions.requireNonNull(result, INVALID, "result is required");
        return new ForecastDay(result.gameDay(), ForecastKind.ACTUAL, result.revenue(), result.costs(),
                result.loanCharges(), result.payroll());
    }

    /**
     * An estimate: the route lines the route-day rule gives for the day's scheduled flights, with today's loan
     * charges and payroll.
     */
    public static ForecastDay estimate(LocalDate gameDay, List<RouteDayLine> lines, long loanCharges, long payroll) {
        Preconditions.requireNonNull(lines, INVALID, "lines are required");
        long turnover = 0;
        long costs = 0;
        for (RouteDayLine line : lines) {
            turnover = Math.addExact(turnover, line.revenue());
            costs = Math.addExact(costs, line.costs());
        }
        return new ForecastDay(gameDay, ForecastKind.ESTIMATE, turnover, costs, loanCharges, payroll);
    }

    public long structuralProfit() {
        return turnover - flightCosts - loanCharges - payroll;
    }
}
