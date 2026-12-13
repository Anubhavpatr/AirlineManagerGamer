package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The aircraft catalogue and a player's fleet. The player id comes only from the validated JWT
 * ({@code sub}): another player's aircraft is "not found".
 */
@RestController
@RequestMapping("/api/fleet")
class FleetController {

    private final GetModelsQuery models;
    private final OrderAircraftUseCase order;
    private final GetFleetQuery fleet;
    private final ConfigureCabinUseCase cabin;
    private final AssignAircraftUseCase assign;
    private final UnassignAircraftUseCase unassign;
    private final RequestCheckUseCase checks;
    private final ScheduleAircraftUseCase schedule;

    FleetController(GetModelsQuery models, OrderAircraftUseCase order, GetFleetQuery fleet,
                    ConfigureCabinUseCase cabin, AssignAircraftUseCase assign, UnassignAircraftUseCase unassign,
                    RequestCheckUseCase checks, ScheduleAircraftUseCase schedule) {
        this.models = models;
        this.order = order;
        this.fleet = fleet;
        this.cabin = cabin;
        this.assign = assign;
        this.unassign = unassign;
        this.checks = checks;
        this.schedule = schedule;
    }

    /** Cheapest first. With {@code routeId}: whether each model fits that route, and how often a week it can fly it. */
    @GetMapping("/models")
    List<ModelResponse> models(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String routeId) {
        List<ModelView> views = routeId == null ? models.listModels(player(jwt))
                : models.listModelsFor(player(jwt), routeId(routeId));
        return views.stream().map(ModelResponse::from).toList();
    }

    /** {@code 202}: the aircraft waits for payment; poll it. */
    @PostMapping("/aircraft")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OrderAircraftResponse order(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OrderAircraftRequest request) {
        return OrderAircraftResponse.from(order.order(new OrderAircraftCommand(player(jwt),
                modelId(request.modelId()), new CabinLayout(request.economy(), request.business(), request.first()))));
    }

    @GetMapping("/aircraft")
    List<AircraftResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return fleet.listAircraft(player(jwt)).stream().map(AircraftResponse::from).toList();
    }

    @GetMapping("/aircraft/{id}")
    AircraftResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return AircraftResponse.from(fleet.getAircraft(player(jwt), aircraftId(id)));
    }

    @PutMapping("/aircraft/{id}/cabin")
    AircraftResponse configureCabin(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                    @Valid @RequestBody CabinRequest request) {
        return AircraftResponse.from(cabin.configureCabin(player(jwt), aircraftId(id),
                new CabinLayout(request.economy(), request.business(), request.first())));
    }

    /** Places {@code weeklyRotations} back to back from Monday 00:00; kept for older clients (ADR 0021). */
    @PutMapping("/aircraft/{id}/assignment")
    AircraftResponse assign(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                            @Valid @RequestBody AssignmentRequest request) {
        return AircraftResponse.from(assign.assign(new AssignAircraftCommand(player(jwt), aircraftId(id),
                routeId(request.routeId()), request.weeklyRotations())));
    }

    /** Replaces the aircraft's whole week (route and departures) in one transaction (ADR 0021). */
    @PutMapping("/aircraft/{id}/schedule")
    AircraftResponse schedule(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                              @Valid @RequestBody ScheduleRequest request) {
        return AircraftResponse.from(schedule.schedule(new ScheduleAircraftCommand(player(jwt), aircraftId(id),
                routeId(request.routeId()), request.departures())));
    }

    /** {@code 204} also when nothing was assigned. */
    @DeleteMapping("/aircraft/{id}/assignment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unassign(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        unassign.unassign(player(jwt), aircraftId(id));
    }

    /** {@code 202}: the check is done once the wallet pays it. */
    @PostMapping("/aircraft/{id}/checks")
    @ResponseStatus(HttpStatus.ACCEPTED)
    CheckResponse requestCheck(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                               @Valid @RequestBody CheckRequest request) {
        return CheckResponse.from(checks.requestCheck(player(jwt), aircraftId(id), CheckType.valueOf(request.type())));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name an aircraft: same answer as an unknown one. */
    private static AircraftId aircraftId(String id) {
        try {
            return AircraftId.of(id);
        } catch (InvariantViolationException e) {
            throw new AircraftNotFoundException("Aircraft " + id + " not found");
        }
    }

    private static AircraftModelId modelId(String id) {
        try {
            return new AircraftModelId(id.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (InvariantViolationException e) {
            throw new ModelNotFoundException("Aircraft model " + id + " not found");
        }
    }

    /** A malformed route id cannot name one of the player's active routes. */
    private static RouteId routeId(String id) {
        try {
            return RouteId.of(id);
        } catch (InvariantViolationException e) {
            throw new RouteNotActiveException("Route " + id + " is not one of your active routes");
        }
    }
}
