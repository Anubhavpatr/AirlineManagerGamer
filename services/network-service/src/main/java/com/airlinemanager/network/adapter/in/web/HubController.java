package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.application.port.in.BuyHubCommand;
import com.airlinemanager.network.application.port.in.BuyHubUseCase;
import com.airlinemanager.network.application.port.in.GetHubsQuery;
import com.airlinemanager.network.domain.exception.HubNotFoundException;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** A player's hubs (ADR 0015). The player id comes only from the validated JWT ({@code sub}). */
@RestController
@RequestMapping("/api/network/hubs")
class HubController {

    private final BuyHubUseCase buyHub;
    private final GetHubsQuery getHubs;

    HubController(BuyHubUseCase buyHub, GetHubsQuery getHubs) {
        this.buyHub = buyHub;
        this.getHubs = getHubs;
    }

    @GetMapping
    List<HubResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return getHubs.listHubs(player(jwt)).stream().map(HubResponse::from).toList();
    }

    @GetMapping("/quote")
    HubQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @RequestParam String iata) {
        return HubQuoteResponse.from(getHubs.quote(player(jwt), Iata.parse(iata)));
    }

    @GetMapping("/{id}")
    HubResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return HubResponse.from(getHubs.getHub(player(jwt), hubId(id)));
    }

    /** {@code 202}: the first hub is {@code ACTIVE} at once; a paid one waits for the wallet. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    BuyHubResponse buy(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BuyHubRequest request) {
        return BuyHubResponse.from(buyHub.buy(new BuyHubCommand(player(jwt), Iata.parse(request.iata()))));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a hub: same answer as an unknown one. */
    private static HubId hubId(String id) {
        try {
            return HubId.of(id);
        } catch (InvariantViolationException e) {
            throw new HubNotFoundException(id);
        }
    }
}
