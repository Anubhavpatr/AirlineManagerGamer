package com.airlinemanager.homeview.application.port.in;

/**
 * Projects the Operations context's daily results into the Home screen (ADR 0023). Each event is
 * applied at most once (inbox); only the latest game day is kept, an older one is stale.
 */
public interface ProjectOperationsUseCase {

    ProjectionOutcome dailyResultSettled(DailyResultSettledFact fact);

    ProjectionOutcome dailyResultUnpaid(DailyResultUnpaidFact fact);
}
