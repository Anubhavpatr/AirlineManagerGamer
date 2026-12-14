package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.LocalDate;

/**
 * Second mini transaction of the results listener (brief M-b): judges the player's unjudged forecast with
 * {@code forecast_game_day <= gameDay} once the result of {@code gameDay} is known. Idempotent: runs on every
 * delivery, also a redelivery, and a forecast is judged once.
 */
public interface JudgeForecastsUseCase {

    /** @return how many forecasts were judged now (0 or 1 in practice) */
    int judge(PlayerId playerId, LocalDate gameDay);
}
