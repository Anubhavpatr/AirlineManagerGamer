package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class GetRoutesService implements GetRoutesQuery {

    private final RouteRepository routes;

    public GetRoutesService(RouteRepository routes) {
        this.routes = routes;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RouteView> listRoutes(PlayerId playerId) {
        return routes.findByPlayer(playerId).stream().map(RouteView::of).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RouteView getRoute(PlayerId playerId, RouteId routeId) {
        return routes.findById(routeId)
                .filter(r -> r.isOwnedBy(playerId))
                .map(RouteView::of)
                .orElseThrow(() -> new RouteNotFoundException(routeId.toString()));
    }
}
