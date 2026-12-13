package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.List;

/** The aircraft catalogue, cheapest first. */
public interface GetModelsQuery {

    /** Without fit information; {@code locked} for the player's gated models not yet unlocked. */
    List<ModelView> listModels(PlayerId playerId);

    /**
     * With {@code fits} and {@code maxWeeklyRotations} for the player's active route, and {@code locked}.
     *
     * @throws com.airlinemanager.fleet.domain.exception.RouteNotActiveException       not the player's active route
     * @throws com.airlinemanager.fleet.domain.exception.AirportsUnavailableException runway categories unknown and world unreachable
     */
    List<ModelView> listModelsFor(PlayerId playerId, RouteId routeId);
}
