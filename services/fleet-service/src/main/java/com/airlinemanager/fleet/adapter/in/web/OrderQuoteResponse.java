package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.domain.model.OrderQuote;

/** {@code GET /api/fleet/orders/quote} answer. Prices in whole CASH units, discount and cap in basis points. */
record OrderQuoteResponse(String modelId, int quantity, long listPrice, int discountBp, long unitPrice, long total,
                          int capBp) {

    static OrderQuoteResponse from(OrderQuote q) {
        return new OrderQuoteResponse(q.modelId().code(), q.quantity(), q.listPrice(), q.discountBp(), q.unitPrice(),
                q.total(), q.capBp());
    }
}
