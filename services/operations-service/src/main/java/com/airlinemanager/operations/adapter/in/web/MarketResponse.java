package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.MarketView;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One open route market (frozen contract, round 7 brief section B). {@code aircraft} is present on
 * {@code GET /routes/{routeId}} only. {@code faresChangeableAt}: game instant (ISO-8601), written as null
 * (never left out) when the fares may change now: the frontend schema needs the key.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record MarketResponse(String routeId, String from, String to, long distanceKm, PerClassDto<Long> fares,
                      PerClassDto<Long> referenceFares, PerClassDto<Long> demandPerDay,
                      PerClassDto<Long> offeredSeatsPerDay, PerClassDto<BigDecimal> loadFactor,
                      long estimatedDailyProfit,
                      @JsonInclude(JsonInclude.Include.ALWAYS) Instant faresChangeableAt,
                      List<EstimateDto.AircraftDto> aircraft) {

    static MarketResponse summary(MarketView v) {
        return of(v, false);
    }

    static MarketResponse detail(MarketView v) {
        return of(v, true);
    }

    private static MarketResponse of(MarketView v, boolean withAircraft) {
        EstimateDto e = EstimateDto.from(v.estimate());
        return new MarketResponse(v.routeId().toString(), v.from().code(), v.to().code(), v.distanceKm(), e.fares(),
                e.referenceFares(), e.demandPerDay(), e.offeredSeatsPerDay(), e.loadFactor(), e.estimatedDailyProfit(),
                v.faresChangeableAt(), withAircraft ? e.aircraft() : null);
    }
}
