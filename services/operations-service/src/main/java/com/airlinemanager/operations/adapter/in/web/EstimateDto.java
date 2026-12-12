package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.model.MarketEstimate;

import java.math.BigDecimal;
import java.util.List;

/** The numbers of a market view or of a simulation result. {@code loadFactor}: fraction 0..1. */
record EstimateDto(PerClassDto<Long> fares, PerClassDto<Long> referenceFares, PerClassDto<Long> demandPerDay,
                   PerClassDto<Long> offeredSeatsPerDay, PerClassDto<BigDecimal> loadFactor,
                   long estimatedDailyProfit, List<AircraftDto> aircraft) {

    record AircraftDto(String aircraftId, int departuresPerWeek, long estimatedDailyProfit) {
    }

    static EstimateDto from(MarketEstimate e) {
        return new EstimateDto(PerClassDto.of(e.fares()), PerClassDto.of(e.referenceFares()),
                PerClassDto.of(e.demandPerDay()), PerClassDto.of(e.offeredSeatsPerDay()), PerClassDto.of(e.loadFactor()),
                e.estimatedDailyProfit(), e.aircraft().stream().map(a -> new AircraftDto(a.aircraftId().toString(),
                        a.departuresPerWeek(), a.estimatedDailyProfit())).toList());
    }
}
