package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.GetHubsQuery;
import com.airlinemanager.network.application.port.in.HubQuoteView;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.HubRouteStats;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.HubNotFoundException;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubPricing;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

public class GetHubsService implements GetHubsQuery {

    private final HubRepository hubs;
    private final RouteRepository routes;
    private final AirportCatalogue airports;
    private final HubPricing pricing;

    public GetHubsService(HubRepository hubs, RouteRepository routes, AirportCatalogue airports, HubPricing pricing) {
        this.hubs = hubs;
        this.routes = routes;
        this.airports = airports;
        this.pricing = pricing;
    }

    @Override
    @Transactional(readOnly = true)
    public List<HubView> listHubs(PlayerId playerId) {
        Map<HubId, HubRouteStats> stats = routes.activeRouteStatsByHub(playerId);
        return hubs.findByPlayer(playerId).stream()
                .map(hub -> HubView.of(hub, stats.getOrDefault(hub.id(), HubRouteStats.NONE)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public HubView getHub(PlayerId playerId, HubId hubId) {
        return hubs.findById(hubId)
                .filter(hub -> hub.isOwnedBy(playerId))
                .map(hub -> HubView.of(hub,
                        routes.activeRouteStatsByHub(playerId).getOrDefault(hubId, HubRouteStats.NONE)))
                .orElseThrow(() -> new HubNotFoundException(hubId.toString()));
    }

    /** Not transactional: the World lookup is a remote call. */
    @Override
    public HubQuoteView quote(PlayerId playerId, Iata iata) {
        AirportProfile airport = airports.findByIata(iata).orElseThrow(() -> new AirportNotFoundException(iata));
        int hubsOwned = hubs.countOwned(playerId);
        return new HubQuoteView(iata, pricing.priceFor(airport.market().annualPassengers(), hubsOwned).amount(),
                pricing.isFree(hubsOwned), hubsOwned);
    }
}
