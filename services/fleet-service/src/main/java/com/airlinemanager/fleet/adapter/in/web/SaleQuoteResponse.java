package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.SaleQuoteView;

/** What the market pays now (whole CASH units), with the age band and wear % it was computed from (ADR 0020). */
record SaleQuoteResponse(long value, long partsValue, int ageBand, int wear) {

    static SaleQuoteResponse from(SaleQuoteView v) {
        return new SaleQuoteResponse(v.value(), v.partsValue(), v.ageBand(), v.wearPercent());
    }
}
