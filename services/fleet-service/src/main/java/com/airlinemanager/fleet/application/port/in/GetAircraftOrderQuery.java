package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.PlayerId;

/** {@code GET /api/fleet/orders/{orderId}}. */
public interface GetAircraftOrderQuery {

    /** @throws com.airlinemanager.fleet.domain.exception.OrderNotFoundException unknown, or another player's */
    AircraftOrderView getOrder(PlayerId playerId, AircraftOrderId orderId);
}
