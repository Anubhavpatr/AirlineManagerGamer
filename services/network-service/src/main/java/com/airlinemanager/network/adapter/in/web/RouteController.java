package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.QuoteRouteQuery;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * A player's routes. The player id comes only from the validated JWT ({@code sub}): a player sees
 * and changes only their own routes; another player's route is "not found".
 */
@RestController
@RequestMapping("/api/network/routes")
class RouteController {

    private final OpenRouteUseCase openRoute;
    private final CloseRouteUseCase closeRoute;
    private final GetRoutesQuery getRoutes;
    private final QuoteRouteQuery quoteRoute;

    RouteController(OpenRouteUseCase openRoute, CloseRouteUseCase closeRoute, GetRoutesQuery getRoutes,
                    QuoteRouteQuery quoteRoute) {
        this.openRoute = openRoute;
        this.closeRoute = closeRoute;
        this.getRoutes = getRoutes;
        this.quoteRoute = quoteRoute;
    }

    /** {@code 202}: the route waits for payment; poll it or watch the Home screen. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    OpenRouteResponse open(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OpenRouteRequest request) {
        return OpenRouteResponse.from(openRoute.open(
                new OpenRouteCommand(player(jwt), Iata.parse(request.from()), Iata.parse(request.to()))));
    }

    /** What a route from the player's hub {@code from} to {@code to} costs now (ADR 0015). */
    @GetMapping("/quote")
    RouteQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @RequestParam String from, @RequestParam String to) {
        return RouteQuoteResponse.from(quoteRoute.quote(player(jwt), Iata.parse(from), Iata.parse(to)));
    }

    @GetMapping
    List<RouteResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return getRoutes.listRoutes(player(jwt)).stream().map(RouteResponse::from).toList();
    }

    @GetMapping("/{id}")
    RouteResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return RouteResponse.from(getRoutes.getRoute(player(jwt), routeId(id)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        closeRoute.close(player(jwt), routeId(id));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a route: same answer as an unknown one. */
    private static RouteId routeId(String id) {
        try {
            return RouteId.of(id);
        } catch (InvariantViolationException e) {
            throw new RouteNotFoundException(id);
        }
    }
}
