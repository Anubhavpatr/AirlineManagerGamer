package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** An active route of a player as the Home screen's globe draws it: two airports and their positions. */
public record HomeRoute(RouteId id, PlayerId playerId, Iata from, Iata to, Coordinates fromPosition,
                        Coordinates toPosition) {

    public static final String INVALID = "home.invalid_route";

    public HomeRoute {
        Preconditions.requireNonNull(id, INVALID, "Route id is required");
        Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
        Preconditions.requireNonNull(from, INVALID, "Origin is required");
        Preconditions.requireNonNull(to, INVALID, "Destination is required");
        Preconditions.requireNonNull(fromPosition, INVALID, "Origin position is required");
        Preconditions.requireNonNull(toPosition, INVALID, "Destination position is required");
    }
}
