package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.UnassignAircraftFromClosedRouteUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.RouteId;

/** Lists the aircraft on the closed route without locks, then unassigns each in its own transaction. */
public class UnassignAircraftFromClosedRouteService implements UnassignAircraftFromClosedRouteUseCase {

    private final AircraftRepository aircraft;
    private final ClosedRouteUnassigner unassigner;

    public UnassignAircraftFromClosedRouteService(AircraftRepository aircraft, ClosedRouteUnassigner unassigner) {
        this.aircraft = aircraft;
        this.unassigner = unassigner;
    }

    @Override
    public int unassignAll(RouteId closedRoute) {
        int unassigned = 0;
        for (AircraftId id : aircraft.findAssignedTo(closedRoute)) {
            if (unassigner.unassign(id, closedRoute)) {
                unassigned++;
            }
        }
        return unassigned;
    }
}
