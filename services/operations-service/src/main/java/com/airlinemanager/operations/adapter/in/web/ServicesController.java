package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.application.port.in.GetServicesQuery;
import com.airlinemanager.operations.domain.exception.InvalidServiceSettingException;
import com.airlinemanager.operations.domain.exception.UnknownServiceException;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The services HTTP API (round 11 brief S-d, frozen; ADR 0038). The player id comes only from the validated JWT.
 * Errors: {@code operations.unknown_service} 404, {@code operations.invalid_setting} 400 (not an integer in
 * −2..2), {@code operations.setting_locked} 409, {@code operations.service_change_cooldown} 409 with
 * {@code changeableAt}; checked in that order.
 */
@RestController
@RequestMapping("/api/operations/services")
class ServicesController {

    private final GetServicesQuery getServices;
    private final ChangeServiceSettingUseCase changeSetting;

    ServicesController(GetServicesQuery getServices, ChangeServiceSettingUseCase changeSetting) {
        this.getServices = getServices;
        this.changeSetting = changeSetting;
    }

    @GetMapping
    ServicesResponse services(@AuthenticationPrincipal Jwt jwt) {
        return ServicesResponse.from(getServices.services(player(jwt)));
    }

    /** Static: the same for every player (a JWT is still required). */
    @GetMapping("/catalogue")
    List<ServiceCatalogueResponse> catalogue() {
        return ServiceCatalogueResponse.ALL;
    }

    /** The setting from the next game day; answers with the {@code GET} body. */
    @PutMapping("/{serviceId}")
    ServicesResponse change(@AuthenticationPrincipal Jwt jwt, @PathVariable String serviceId,
                            @RequestBody(required = false) JsonNode body) {
        ServiceId service = ServiceId.parseOrNull(serviceId);
        if (service == null) {
            throw new UnknownServiceException(serviceId);
        }
        PlayerId player = player(jwt);
        changeSetting.changeSetting(player, service, setting(body));
        return ServicesResponse.from(getServices.services(player));
    }

    /** {@code setting}: an integer (JSON number without a fraction) in −2..2; anything else is invalid. */
    static int setting(JsonNode body) {
        JsonNode setting = body == null ? null : body.get("setting");
        if (setting == null || !setting.isIntegralNumber() || !setting.canConvertToInt()) {
            throw new InvalidServiceSettingException(setting == null ? "missing" : setting.toString());
        }
        int value = setting.intValue();
        if (value < -2 || value > 2) {
            throw new InvalidServiceSettingException(String.valueOf(value));
        }
        return value;
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }
}
