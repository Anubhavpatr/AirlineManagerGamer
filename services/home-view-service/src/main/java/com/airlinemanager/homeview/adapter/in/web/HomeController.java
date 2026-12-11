package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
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

    HomeController(GetHomeDashboardQuery getDashboard, GetGameTimeQuery getGameTime) {
        this.getDashboard = getDashboard;
        this.getGameTime = getGameTime;
    }

    @GetMapping("/api/home/me")
    HomeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return HomeResponse.from(getDashboard.getDashboard(PlayerId.of(jwt.getSubject())), getGameTime.getGameTime());
    }
}
