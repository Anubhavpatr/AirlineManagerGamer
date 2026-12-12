package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.application.port.in.GetResultsQuery;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The player's latest daily results, newest first. */
public class GetResultsService implements GetResultsQuery {

    private final DailyResultRepository results;

    public GetResultsService(DailyResultRepository results) {
        this.results = results;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DailyResult> latestResults(PlayerId playerId, int days) {
        Preconditions.require(days >= 1 && days <= MAX_DAYS, "request.invalid", "days must be 1 to " + MAX_DAYS);
        return results.findLatest(playerId, days);
    }
}
