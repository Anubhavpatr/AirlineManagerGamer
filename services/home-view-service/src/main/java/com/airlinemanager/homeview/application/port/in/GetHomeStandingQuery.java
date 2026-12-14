package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

public interface GetHomeStandingQuery {

    /** Empty until the player's first progression event. */
    Optional<HomeStanding> getStanding(PlayerId playerId);
}
