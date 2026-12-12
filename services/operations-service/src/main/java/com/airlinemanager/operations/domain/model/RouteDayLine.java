package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** One route's part of a {@link DailyResult}: passengers carried (both legs), revenue and costs in whole CASH. */
public record RouteDayLine(RouteId routeId, long passengers, long revenue, long costs) {

    public RouteDayLine {
        Preconditions.requireNonNull(routeId, DailyResult.INVALID, "routeId is required");
        Preconditions.require(passengers >= 0 && revenue >= 0 && costs >= 0, DailyResult.INVALID,
                "A line's numbers must not be negative");
    }
}
