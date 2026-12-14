package com.airlinemanager.homeview.application.port.in;

/** Projects the Progression context's standing events into the Home screen (ADR 0031). */
public interface ProjectStandingUseCase {

    ProjectionOutcome starsChanged(StarsChangedFact fact);

    ProjectionOutcome rankRecorded(RankRecordedFact fact);
}
