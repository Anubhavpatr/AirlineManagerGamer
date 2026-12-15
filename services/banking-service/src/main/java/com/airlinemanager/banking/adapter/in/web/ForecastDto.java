package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.model.MarketForecast;

import java.time.LocalDate;

/**
 * Round 12 (brief M-d): the forecast block of a market loan; {@code actual} and {@code scoreChange} are {@code null}
 * until it is judged ({@code actual} stays {@code null} when the day had no result).
 */
record ForecastDto(LocalDate forecastGameDay, long forecast, Long actual, Integer scoreChange) {

    static ForecastDto from(MarketForecast f) {
        return f == null ? null : new ForecastDto(f.forecastGameDay(), f.forecast(), f.actual().orElse(null),
                f.scoreChange().orElse(null));
    }
}
