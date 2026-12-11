package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeRoutesQuery;
import com.airlinemanager.homeview.application.port.out.HomeRouteRepository;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class GetHomeRoutesService implements GetHomeRoutesQuery {

    private final HomeRouteRepository routes;

    public GetHomeRoutesService(HomeRouteRepository routes) {
        this.routes = routes;
    }

    @Override
    @Transactional(readOnly = true)
    public List<HomeRoute> getRoutes(PlayerId playerId) {
        return routes.findOpenByPlayer(playerId);
    }
}
