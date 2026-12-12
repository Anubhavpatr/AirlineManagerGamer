package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.util.List;

/** The player's open route markets. */
public interface GetMarketsQuery {

    List<MarketView> listMarkets(PlayerId playerId);

    /** @throws com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException unknown, closed or another player's */
    MarketView getMarket(PlayerId playerId, RouteId routeId);
}
