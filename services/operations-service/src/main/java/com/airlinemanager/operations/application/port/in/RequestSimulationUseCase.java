package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

/** A paid simulation of fares on one of the player's open routes. */
public interface RequestSimulationUseCase {

    StudyView requestSimulation(PlayerId playerId, RouteId routeId, Fares fares);
}
