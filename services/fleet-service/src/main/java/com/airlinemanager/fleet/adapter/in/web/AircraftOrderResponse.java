package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftOrderView;
import com.airlinemanager.fleet.domain.model.AircraftId;

import java.util.List;

/**
 * An order as {@code POST /api/fleet/orders} (202) and {@code GET /api/fleet/orders/{orderId}} return it.
 * {@code status}: {@code PAYMENT_PENDING | PAID | COMPLETED | REJECTED | TIMED_OUT}; {@code aircraftIds}: the
 * aircraft created so far ({@code created} of them).
 */
record AircraftOrderResponse(String orderId, String modelId, int quantity, long unitPrice, int discountBp, long total,
                             String status, int created, List<String> aircraftIds) {

    static AircraftOrderResponse from(AircraftOrderView o) {
        return new AircraftOrderResponse(o.orderId().toString(), o.modelId(), o.quantity(), o.unitPrice(),
                o.discountBp(), o.total(), o.status().name(), o.created(),
                o.aircraftIds().stream().map(AircraftId::toString).toList());
    }
}
