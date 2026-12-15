package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.domain.exception.InvalidDaysException;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The cargo HTTP API (round 13 brief C-e, frozen; ADR 0044). The player id comes only from the validated JWT. Writes
 * are refused with {@code cargo.not_unlocked} until research has opened cargo, before anything else is checked.
 */
@RestController
@RequestMapping("/api/cargo")
class CargoController {

    static final int MAX_DAYS = 14;

    private final GetCargoQuery query;
    private final ChangeRateUseCase changeRate;
    private final ChangeCargoServiceUseCase changeService;

    CargoController(GetCargoQuery query, ChangeRateUseCase changeRate, ChangeCargoServiceUseCase changeService) {
        this.query = query;
        this.changeRate = changeRate;
        this.changeService = changeService;
    }

    @GetMapping
    CargoResponse cargo(@AuthenticationPrincipal Jwt jwt) {
        return CargoResponse.from(query.cargo(player(jwt)));
    }

    /** The rate from the next game day; answers with the route's row. */
    @PutMapping("/routes/{routeId}/rate")
    CargoRouteResponse rate(@AuthenticationPrincipal Jwt jwt, @PathVariable String routeId,
                            @RequestBody(required = false) JsonNode body) {
        JsonNode rate = body == null ? null : body.get("rate");
        return CargoRouteResponse.from(changeRate.changeRate(player(jwt), routeId,
                rate != null && rate.isIntegralNumber() && rate.canConvertToLong() ? rate.longValue() : null));
    }

    @GetMapping("/services")
    CargoServicesResponse services(@AuthenticationPrincipal Jwt jwt) {
        return CargoServicesResponse.from(query.services(player(jwt)));
    }

    /** The setting from the next game day; answers with the {@code GET} body. */
    @PutMapping("/services/{serviceId}")
    CargoServicesResponse service(@AuthenticationPrincipal Jwt jwt, @PathVariable String serviceId,
                                  @RequestBody(required = false) JsonNode body) {
        JsonNode setting = body == null ? null : body.get("setting");
        return CargoServicesResponse.from(changeService.change(player(jwt), serviceId,
                setting != null && setting.isIntegralNumber() && setting.canConvertToInt() ? setting.intValue()
                        : null));
    }

    /** The newest settled days, newest first. */
    @GetMapping("/results")
    List<CargoDayResponse> results(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "7") String days) {
        return query.results(player(jwt), days(days)).stream().map(CargoDayResponse::from).toList();
    }

    private static int days(String raw) {
        try {
            int days = Integer.parseInt(raw);
            if (days >= 1 && days <= MAX_DAYS) {
                return days;
            }
        } catch (NumberFormatException e) {
            // answered below
        }
        throw new InvalidDaysException(raw);
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }
}
