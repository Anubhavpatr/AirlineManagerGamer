package com.airlinemanager.banking.adapter.in.web;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * {@code POST /api/banking/market-loans}: request shape only. {@code forecast} is read leniently so that a missing,
 * {@code null}, fractional or non-numeric forecast answers {@code banking.invalid_forecast} (brief M-d), not the
 * generic {@code request.invalid}.
 */
record MarketLoanRequest(@NotBlank String bankId, @NotNull Long principal, @NotNull Integer termWeeks,
                         JsonNode forecast) {

    /** The forecast as a whole number, or {@code null} (refused by the domain as {@code banking.invalid_forecast}). */
    Long forecastValue() {
        return forecast != null && forecast.isIntegralNumber() && forecast.canConvertToLong() ? forecast.asLong() : null;
    }
}
