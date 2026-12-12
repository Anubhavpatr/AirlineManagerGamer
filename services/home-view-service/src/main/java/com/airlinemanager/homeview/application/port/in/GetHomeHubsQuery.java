package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.List;

public interface GetHomeHubsQuery {

    /** The player's hubs in the order they were opened (then IATA, then id); empty if there are none. */
    List<HomeHub> getHubs(PlayerId playerId);
}
