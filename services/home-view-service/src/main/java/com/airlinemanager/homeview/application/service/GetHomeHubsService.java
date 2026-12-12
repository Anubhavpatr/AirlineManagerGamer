package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeHubsQuery;
import com.airlinemanager.homeview.application.port.out.HomeHubRepository;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class GetHomeHubsService implements GetHomeHubsQuery {

    private final HomeHubRepository hubs;

    public GetHomeHubsService(HomeHubRepository hubs) {
        this.hubs = hubs;
    }

    @Override
    @Transactional(readOnly = true)
    public List<HomeHub> getHubs(PlayerId playerId) {
        return hubs.findByPlayer(playerId);
    }
}
