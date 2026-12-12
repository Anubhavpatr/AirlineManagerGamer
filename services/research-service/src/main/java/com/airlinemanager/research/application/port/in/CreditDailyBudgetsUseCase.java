package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** The work of job {@code research.budget}: credit each player's daily R$ budget, oldest day first. */
public interface CreditDailyBudgetsUseCase {

    int MAX_BATCH = 25;

    /** The current game day, or empty while the game clock has not started. */
    Optional<LocalDate> currentGameDay();

    /** Players with a day due after {@code after} (null: from the start), {@code FOR UPDATE SKIP LOCKED}, ≤ {@code limit}. */
    List<PlayerId> claimDue(PlayerId after, LocalDate today, int limit);

    /** One mini transaction: credits (or skips) the player's next due day. */
    BudgetOutcome creditNext(PlayerId playerId, LocalDate today);
}
