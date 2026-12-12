package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;

/** What the market pays for one of the player's aircraft right now (ADR 0020). Read without locks. */
public interface GetSaleQuoteQuery {

    /**
     * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException     unknown, or not the player's
     * @throws com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException not in service
     */
    SaleQuoteView quote(PlayerId playerId, AircraftId aircraftId);
}
