package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.model.PlayerId;

/** Round 12 (brief M-c): the player's structural forecast by column. Reads only, no lock. */
public interface GetForecastQuery {

    StructuralForecast forecast(PlayerId playerId);
}
