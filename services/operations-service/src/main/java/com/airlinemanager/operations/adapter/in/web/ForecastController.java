package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.GetForecastQuery;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Round 12 part 2 (brief M-c, M-d): the structural forecast by column. The player id comes from the JWT. */
@RestController
@RequestMapping("/api/operations")
class ForecastController {

    private final GetForecastQuery getForecast;

    ForecastController(GetForecastQuery getForecast) {
        this.getForecast = getForecast;
    }

    @GetMapping("/forecast")
    ForecastResponse forecast(@AuthenticationPrincipal Jwt jwt) {
        return ForecastResponse.from(getForecast.forecast(PlayerId.of(jwt.getSubject())));
    }
}
