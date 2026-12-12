package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.GetMarketsQuery;
import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.model.MarketStatus;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Read side of the route markets. Another player's route, or a closed one, is not found. */
public class GetMarketsService implements GetMarketsQuery {

    private final RouteMarketRepository markets;
    private final MarketViews views;

    public GetMarketsService(RouteMarketRepository markets, MarketViews views) {
        this.markets = markets;
        this.views = views;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MarketView> listMarkets(PlayerId playerId) {
        return markets.findOpenByPlayer(playerId).stream().map(views::of).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MarketView getMarket(PlayerId playerId, RouteId routeId) {
        return markets.findById(routeId)
                .filter(m -> m.isOwnedBy(playerId) && m.status() == MarketStatus.OPEN)
                .map(views::of)
                .orElseThrow(() -> new RouteMarketNotFoundException(routeId));
    }
}
