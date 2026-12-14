package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeFleetQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeHubsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeOperationsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeStandingQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeRoutesQuery;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The player id comes only from the validated JWT: a player can never read another's dashboard. */
@RestController
class HomeController {

    private final GetHomeDashboardQuery getDashboard;
    private final GetGameTimeQuery getGameTime;
    private final GetHomeRoutesQuery getRoutes;
    private final GetHomeFleetQuery getFleet;
    private final GetHomeHubsQuery getHubs;
    private final GetHomeOperationsQuery getOperations;
    private final GetHomeStandingQuery getStanding;

    HomeController(GetHomeDashboardQuery getDashboard, GetGameTimeQuery getGameTime, GetHomeRoutesQuery getRoutes,
                   GetHomeFleetQuery getFleet, GetHomeHubsQuery getHubs, GetHomeOperationsQuery getOperations,
                   GetHomeStandingQuery getStanding) {
        this.getDashboard = getDashboard;
        this.getGameTime = getGameTime;
        this.getRoutes = getRoutes;
        this.getFleet = getFleet;
        this.getHubs = getHubs;
        this.getOperations = getOperations;
        this.getStanding = getStanding;
    }

    @GetMapping("/api/home/me")
    HomeResponse me(@AuthenticationPrincipal Jwt jwt) {
        PlayerId playerId = PlayerId.of(jwt.getSubject());
        // The dashboard first: until its row exists the answer stays 404 home.not_ready, even if
        // routes, fleet counters or hubs were already projected.
        HomeDashboard dashboard = getDashboard.getDashboard(playerId);
        return HomeResponse.from(dashboard, getGameTime.getGameTime(), getRoutes.getRoutes(playerId),
                getFleet.getFleet(playerId), getHubs.getHubs(playerId), getOperations.getOperations(playerId),
                getStanding.getStanding(playerId));
    }
}
