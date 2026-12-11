package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.RouteQuoteView;
import com.airlinemanager.network.domain.model.RouteQuote;

/** {@code GET /api/network/routes/quote}: prices in whole CASH units, discounts in percent (ADR 0015). */
record RouteQuoteResponse(String from, String to, long distanceKm, long grossPrice, int discountPercent, long price,
                          int routesOpenedAtHub, int nextDiscountPercent) {

    static RouteQuoteResponse from(RouteQuoteView view) {
        RouteQuote q = view.quote();
        return new RouteQuoteResponse(view.from().code(), view.to().code(), q.distanceKm(), q.grossPrice().amount(),
                q.discountPercent(), q.price().amount(), q.routesOpenedAtHub(), q.nextDiscountPercent());
    }
}
