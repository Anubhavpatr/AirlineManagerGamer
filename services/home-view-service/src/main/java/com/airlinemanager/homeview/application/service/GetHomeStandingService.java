package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeStandingQuery;
import com.airlinemanager.homeview.application.port.out.HomeStandingRepository;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public class GetHomeStandingService implements GetHomeStandingQuery {

    private final HomeStandingRepository standings;

    public GetHomeStandingService(HomeStandingRepository standings) {
        this.standings = standings;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<HomeStanding> getStanding(PlayerId playerId) {
        return standings.findById(playerId);
    }
}
