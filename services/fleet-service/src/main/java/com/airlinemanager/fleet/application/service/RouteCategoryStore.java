package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import org.springframework.transaction.annotation.Transactional;

/** The transactional half of {@link RouteResolver}: keeps looked-up runway categories on the replica row. */
public class RouteCategoryStore {

    private final RouteReplica replica;

    public RouteCategoryStore(RouteReplica replica) {
        this.replica = replica;
    }

    @Transactional
    public void storeCategories(RouteId routeId, RunwayCategory from, RunwayCategory to) {
        replica.findByIdForUpdate(routeId)
                .filter(r -> !r.hasCategories())
                .ifPresent(r -> replica.save(r.withCategories(from, to)));
    }
}
