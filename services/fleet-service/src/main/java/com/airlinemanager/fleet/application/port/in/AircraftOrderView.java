package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.OrderStatus;

import java.util.List;

/**
 * Read view of a multiple-aircraft order (ADR 0039). Prices in whole CASH units.
 *
 * @param aircraftIds the aircraft created so far, in order ({@code created} of them)
 */
public record AircraftOrderView(AircraftOrderId orderId, String modelId, int quantity, long unitPrice,
                                int discountBp, long total, OrderStatus status, int created,
                                List<AircraftId> aircraftIds) {

    public AircraftOrderView {
        aircraftIds = List.copyOf(aircraftIds);
    }

    public static AircraftOrderView of(AircraftOrder o) {
        return new AircraftOrderView(o.id(), o.modelId().code(), o.quantity(), o.unitPrice().amount(),
                o.discountBp(), o.total().amount(), o.status(), o.created(), o.aircraftIds());
    }
}
