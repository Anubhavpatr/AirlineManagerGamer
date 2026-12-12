package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;

import java.util.List;
import java.util.Optional;

/** {@link DailyResult} aggregates with their route lines. */
public interface DailyResultRepository {

    /**
     * Inserts a new result; never updates. The unique key {@code (player_id, game_day)} is the backstop:
     * a second result for the same day fails the transaction.
     */
    void insert(DailyResult result);

    /** {@code PESSIMISTIC_WRITE}, by the day's wallet request id. */
    Optional<DailyResult> findByRequestIdForUpdate(RequestId requestId);

    void save(DailyResult result);

    /** The player's newest {@code days} results, newest first. */
    List<DailyResult> findLatest(PlayerId playerId, int days);
}
