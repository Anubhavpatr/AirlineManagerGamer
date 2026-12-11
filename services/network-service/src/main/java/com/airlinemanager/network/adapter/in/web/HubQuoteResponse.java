package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.HubQuoteView;

/** {@code GET /api/network/hubs/quote}: {@code price} whole CASH units, 0 when {@code free}. */
record HubQuoteResponse(String iata, long price, boolean free, int hubsOwned) {

    static HubQuoteResponse from(HubQuoteView q) {
        return new HubQuoteResponse(q.iata().code(), q.price(), q.free(), q.hubsOwned());
    }
}
