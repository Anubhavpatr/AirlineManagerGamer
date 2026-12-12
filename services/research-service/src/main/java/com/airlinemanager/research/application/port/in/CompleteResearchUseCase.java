package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.PlayerId;

import java.util.List;

/** The work of job {@code research.completion}: complete running researches whose time is up. */
public interface CompleteResearchUseCase {

    int MAX_BATCH = 25;

    /** Players with a due research after {@code after} (null: from the start), {@code FOR UPDATE SKIP LOCKED}. */
    List<PlayerId> claimDue(PlayerId after, int limit);

    /** One mini transaction: the player's due research DONE and {@code ResearchCompleted}. */
    JobRowOutcome completeNext(PlayerId playerId);
}
