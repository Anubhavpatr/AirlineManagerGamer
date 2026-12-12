package com.airlinemanager.research.application.port.out;

import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** {@code player_research} with its {@code research_progress} and {@code research_payment} children. */
public interface PlayerResearchRepository {

    /** Advisory xact lock {@code research.cursor:<playerId>}: serialises opening the profile and cursor. */
    void lockForCreation(PlayerId playerId);

    Optional<PlayerResearch> find(PlayerId playerId);

    /** The root row {@code PESSIMISTIC_WRITE}, children loaded under it. */
    Optional<PlayerResearch> findForUpdate(PlayerId playerId);

    /** The root row {@code FOR UPDATE SKIP LOCKED}: empty if absent or held elsewhere. */
    Optional<PlayerResearch> findForUpdateSkipLocked(PlayerId playerId);

    void insert(PlayerResearch research);

    void save(PlayerResearch research);

    /** The player whose research payment has this request id (plain read; lock afterwards). */
    Optional<PlayerId> findPlayerByPaymentRequest(RequestId requestId);

    /** Players after {@code after} with an IN_PROGRESS item due at {@code now}, {@code FOR UPDATE SKIP LOCKED}. */
    List<PlayerId> claimCompletionDueSkipLocked(PlayerId after, Instant now, int limit);

    /** Players after {@code after} with a PAYMENT_PENDING item requested at or before {@code cutoff}, {@code SKIP LOCKED}. */
    List<PlayerId> claimPaymentOverdueSkipLocked(PlayerId after, Instant cutoff, int limit);
}
