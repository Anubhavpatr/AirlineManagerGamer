package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.GameTime;

import java.util.Optional;

/** The same for every player. Empty until {@code world.GameWorldStarted} has been projected. */
public interface GetGameTimeQuery {

    Optional<GameTime> getGameTime();
}
