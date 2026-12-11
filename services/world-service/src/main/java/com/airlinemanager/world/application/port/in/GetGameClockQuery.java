package com.airlinemanager.world.application.port.in;

public interface GetGameClockQuery {

    /** @throws com.airlinemanager.world.domain.exception.GameWorldNotStartedException */
    GameClockView getClock();
}
