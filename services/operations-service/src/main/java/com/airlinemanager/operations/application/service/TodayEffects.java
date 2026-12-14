package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.PlayerId;

/** The effects of the player's characteristics and spending level on the current game day (market views). */
@FunctionalInterface
public interface TodayEffects {

    /** Changes nothing (tests and callers without characteristics). */
    TodayEffects NEUTRAL = playerId -> DayEffects.NEUTRAL;

    DayEffects of(PlayerId playerId);
}
