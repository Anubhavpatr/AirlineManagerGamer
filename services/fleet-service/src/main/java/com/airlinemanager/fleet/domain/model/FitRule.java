package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.RunwayTooShortException;

/**
 * An aircraft can serve a route when {@code model.rangeKm >= route.distanceKm} and
 * {@code model.category <= min(origin.runwayCategory, destination.runwayCategory)} (ADR 0011).
 */
public final class FitRule {

    public static final String CATEGORIES_UNKNOWN = "fleet.runway_categories_unknown";

    private FitRule() {
    }

    /**
     * @throws OutOfRangeException     the route is longer than the model's range
     * @throws RunwayTooShortException an airport's runway category is below the model's
     */
    public static void requireFits(ModelSnapshot model, OwnedRoute route) {
        if (model.rangeKm() < route.distanceKm()) {
            throw new OutOfRangeException("A " + model.name() + " flies " + model.rangeKm() + " km; the route is "
                    + route.distanceKm() + " km");
        }
        RunwayCategory runway = categoryOf(route);
        if (!runway.accepts(model.category())) {
            throw new RunwayTooShortException("A " + model.name() + " needs runway category " + model.category().value()
                    + "; the route's shortest is " + runway.value());
        }
    }

    public static boolean fits(ModelSnapshot model, OwnedRoute route) {
        return model.rangeKm() >= route.distanceKm() && categoryOf(route).accepts(model.category());
    }

    private static RunwayCategory categoryOf(OwnedRoute route) {
        return route.runwayCategory().orElseThrow(() -> new InvariantViolationException(
                CATEGORIES_UNKNOWN, "Runway categories of route " + route.id() + " are not known yet"));
    }
}
