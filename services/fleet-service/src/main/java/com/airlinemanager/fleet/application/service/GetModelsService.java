package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.FitRule;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RoundTrip;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.List;
import java.util.Set;

/** Not transactional as a whole: the route's runway categories may need a remote lookup first. */
public class GetModelsService implements GetModelsQuery {

    private final AircraftModelCatalogue catalogue;
    private final RouteResolver routes;
    private final ModelUnlocks unlocks;

    public GetModelsService(AircraftModelCatalogue catalogue, RouteResolver routes, ModelUnlocks unlocks) {
        this.catalogue = catalogue;
        this.routes = routes;
        this.unlocks = unlocks;
    }

    @Override
    public List<ModelView> listModels(PlayerId playerId) {
        Set<AircraftModelId> unlocked = unlocks.unlockedBy(playerId);
        return catalogue.findAll().stream().map(m -> new ModelView(m, null, null, m.isLockedFor(unlocked))).toList();
    }

    @Override
    public List<ModelView> listModelsFor(PlayerId playerId, RouteId routeId) {
        OwnedRoute route = routes.activeRouteWithCategories(playerId, routeId);
        Set<AircraftModelId> unlocked = unlocks.unlockedBy(playerId);
        return catalogue.findAll().stream().map(m -> new ModelView(m, FitRule.fits(m.snapshot(), route),
                RoundTrip.of(route.distanceKm(), m.cruiseKmh()).maxWeeklyRotations(), m.isLockedFor(unlocked))).toList();
    }
}
