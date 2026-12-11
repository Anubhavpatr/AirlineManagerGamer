package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

public interface GetHomeFleetQuery {

    /** The player's fleet counters; empty until the first fleet event of the player is projected. */
    Optional<HomeFleet> getFleet(PlayerId playerId);
}
