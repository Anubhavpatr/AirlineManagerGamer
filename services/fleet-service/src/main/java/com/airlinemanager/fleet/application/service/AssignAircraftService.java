package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;

/**
 * Checks the aircraft and resolves the route's runway categories first, outside any transaction
 * (the lookup may be a remote call, ADR 0001), then hands over to {@link AircraftAssigner}.
 */
public class AssignAircraftService implements AssignAircraftUseCase {

    private final AircraftRepository aircraft;
    private final RouteResolver routes;
    private final AircraftAssigner assigner;

    public AssignAircraftService(AircraftRepository aircraft, RouteResolver routes, AircraftAssigner assigner) {
        this.aircraft = aircraft;
        this.routes = routes;
        this.assigner = assigner;
    }

    @Override
    public AircraftView assign(AssignAircraftCommand command) {
        aircraft.findById(command.aircraftId()).filter(a -> a.isOwnedBy(command.playerId()))
                .orElseThrow(() -> new AircraftNotFoundException("No aircraft " + command.aircraftId()));
        routes.activeRouteWithCategories(command.playerId(), command.routeId());
        return assigner.assign(command);
    }
}
