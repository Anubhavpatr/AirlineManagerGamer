package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What the market pays for an aircraft right now (ADR 0020).
 *
 * @param value       the sale value, whole CASH units, never below {@code partsValue}
 * @param partsValue  the floor: 10 % of the purchase price
 * @param ageBand     1..5, the band the value was computed with
 * @param wearPercent 0..100, the wear the value was computed with
 */
public record SaleQuote(long value, long partsValue, int ageBand, int wearPercent) {

    public static final String INVALID = "fleet.invalid_sale_quote";

    public SaleQuote {
        Preconditions.require(partsValue >= 0 && value >= partsValue, INVALID, "value must be at least the parts value");
        Preconditions.require(ageBand >= 1 && ageBand <= WearRules.MAX_AGE_BAND, INVALID, "ageBand must be 1..5");
        Preconditions.require(wearPercent >= 0 && wearPercent <= WearRules.MAX_PERCENT, INVALID,
                "wearPercent must be 0..100");
    }
}
