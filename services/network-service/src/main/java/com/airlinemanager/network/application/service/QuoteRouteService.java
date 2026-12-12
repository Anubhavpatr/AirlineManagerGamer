package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.QuoteRouteQuery;
import com.airlinemanager.network.application.port.in.RouteQuoteView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RoutePricing;

/**
 * The route quote without side effects or locks. Not one transaction: the World lookup is a remote
 * call, and each repository read runs on its own.
 */
public class QuoteRouteService implements QuoteRouteQuery {

    private final HubRepository hubs;
    private final RouteRepository routes;
    private final AirportCatalogue airports;
    private final RoutePricing pricing;

    public QuoteRouteService(HubRepository hubs, RouteRepository routes, AirportCatalogue airports,
                             RoutePricing pricing) {
        this.hubs = hubs;
        this.routes = routes;
        this.airports = airports;
        this.pricing = pricing;
    }

    @Override
    public RouteQuoteView quote(PlayerId playerId, Iata from, Iata to) {
        Route.requireDifferent(from, to);
        Hub hub = hubs.findActiveByPlayerAndIata(playerId, from).orElseThrow(() -> new HubRequiredException(from));
        AirportRef destination = airports.findByIata(to).orElseThrow(() -> new AirportNotFoundException(to)).ref();
        long distanceKm = hub.airport().ref().location().distanceKmTo(destination.location());
        pricing.requireFarEnough(from, to, distanceKm);
        return new RouteQuoteView(from, to, pricing.quote(distanceKm, routes.countOpenedAtHub(hub.id())));
    }
}
