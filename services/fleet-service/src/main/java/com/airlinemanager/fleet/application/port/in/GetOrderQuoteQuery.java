package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.OrderQuote;
import com.airlinemanager.fleet.domain.model.PlayerId;

/** {@code GET /api/fleet/orders/quote}: the price of an order under the player's cap (ADR 0039). */
public interface GetOrderQuoteQuery {

    /**
     * @param quantity may be {@code null} (missing): {@code fleet.invalid_quantity}
     * @throws com.airlinemanager.fleet.domain.exception.InvalidQuantityException outside 1..10
     * @throws com.airlinemanager.fleet.domain.exception.ModelNotFoundException   unknown model
     * @throws com.airlinemanager.fleet.domain.exception.ModelLockedException     gated and not unlocked
     */
    OrderQuote quote(PlayerId playerId, AircraftModelId modelId, Integer quantity);
}
