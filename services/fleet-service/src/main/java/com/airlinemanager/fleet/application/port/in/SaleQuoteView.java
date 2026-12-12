package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.SaleQuote;

/**
 * A sale quote. Amounts in whole CASH units.
 *
 * @param wearPercent 0..100
 */
public record SaleQuoteView(AircraftId aircraftId, long value, long partsValue, int ageBand, int wearPercent) {

    public static SaleQuoteView of(AircraftId aircraftId, SaleQuote quote) {
        return new SaleQuoteView(aircraftId, quote.value(), quote.partsValue(), quote.ageBand(), quote.wearPercent());
    }
}
