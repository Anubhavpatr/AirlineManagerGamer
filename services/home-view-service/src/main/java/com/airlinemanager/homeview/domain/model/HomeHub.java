package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** A player's hub as the Home screen shows it: the airport and its position on the globe (ADR 0014). */
public record HomeHub(HubId id, PlayerId playerId, Iata iata, Coordinates position) {

    public static final String INVALID = "home.invalid_hub";

    public HomeHub {
        Preconditions.requireNonNull(id, INVALID, "Hub id is required");
        Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
        Preconditions.requireNonNull(iata, INVALID, "Airport is required");
        Preconditions.requireNonNull(position, INVALID, "Position is required");
    }
}
