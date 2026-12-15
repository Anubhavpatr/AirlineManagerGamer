package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/operations/forecast} (brief M-d): {@code gameDay} {@code null} and {@code days} empty before the
 * game world starts; otherwise four days in order, each {@code ACTUAL} or {@code ESTIMATE}.
 */
record ForecastResponse(LocalDate gameDay, List<DayDto> days) {

    record DayDto(LocalDate gameDay, String kind, long turnover, long flightCosts, long loanCharges, long payroll,
                  long structuralProfit) {

        static DayDto from(ForecastDay d) {
            return new DayDto(d.gameDay(), d.kind().name(), d.turnover(), d.flightCosts(), d.loanCharges(),
                    d.payroll(), d.structuralProfit());
        }
    }

    static ForecastResponse from(StructuralForecast f) {
        return new ForecastResponse(f.gameDay(), f.days().stream().map(DayDto::from).toList());
    }
}
