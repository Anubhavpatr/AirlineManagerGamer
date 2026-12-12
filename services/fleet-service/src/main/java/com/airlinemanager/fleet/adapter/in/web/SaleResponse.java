package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.SaleView;

/** {@code 202} answer to a sale: the aircraft is sold; {@code value} is credited to the wallet under {@code requestId}. */
record SaleResponse(String aircraftId, long value, String requestId) {

    static SaleResponse from(SaleView v) {
        return new SaleResponse(v.aircraftId().toString(), v.value(), v.requestId().toString());
    }
}
