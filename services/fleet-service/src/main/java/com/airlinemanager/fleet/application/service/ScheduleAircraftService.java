package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;

/**
 * Like {@link AssignAircraftService}: checks the aircraft and resolves the route's runway
 * categories outside any transaction (the lookup may be a remote call), then hands over to
 * {@link AircraftAssigner#reschedule}, which takes the same locks in the same order as an assignment.
 */
public class ScheduleAircraftService implements ScheduleAircraftUseCase {

    private final AircraftRepository aircraft;
    private final RouteResolver routes;
    private final AircraftAssigner assigner;

    public ScheduleAircraftService(AircraftRepository aircraft, RouteResolver routes, AircraftAssigner assigner) {
        this.aircraft = aircraft;
        this.routes = routes;
        this.assigner = assigner;
    }

    @Override
    public AircraftView schedule(ScheduleAircraftCommand command) {
        aircraft.findById(command.aircraftId()).filter(a -> a.isOwnedBy(command.playerId()))
                .orElseThrow(() -> new AircraftNotFoundException("No aircraft " + command.aircraftId()));
        routes.activeRouteWithCategories(command.playerId(), command.routeId());
        return assigner.reschedule(command);
    }
}
