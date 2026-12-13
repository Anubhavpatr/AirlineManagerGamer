package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

public interface GetStandingQuery {

    StandingView standing(PlayerId playerId);
}
