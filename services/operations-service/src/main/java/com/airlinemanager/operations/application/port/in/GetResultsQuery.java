package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.util.List;

/** The player's latest daily results, newest first. */
public interface GetResultsQuery {

    int MAX_DAYS = 60;

    List<DailyResult> latestResults(PlayerId playerId, int days);
}
