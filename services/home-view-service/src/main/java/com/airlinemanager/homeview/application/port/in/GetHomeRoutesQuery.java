package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.List;

public interface GetHomeRoutesQuery {

    /** The player's open routes, ordered by origin, destination and id; empty if there are none. */
    List<HomeRoute> getRoutes(PlayerId playerId);
}
