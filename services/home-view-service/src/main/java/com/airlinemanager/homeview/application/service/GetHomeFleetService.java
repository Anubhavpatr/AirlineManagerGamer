package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeFleetQuery;
import com.airlinemanager.homeview.application.port.out.HomeFleetRepository;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public class GetHomeFleetService implements GetHomeFleetQuery {

    private final HomeFleetRepository fleets;

    public GetHomeFleetService(HomeFleetRepository fleets) {
        this.fleets = fleets;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<HomeFleet> getFleet(PlayerId playerId) {
        return fleets.findById(playerId);
    }
}
