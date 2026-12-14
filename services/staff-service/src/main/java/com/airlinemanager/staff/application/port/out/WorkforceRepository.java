package com.airlinemanager.staff.application.port.out;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.Workforce;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link Workforce} aggregates with their hiring and (round 12) training requests. Lock order: the workforce row,
 * then its request rows (read and written only under it).
 */
public interface WorkforceRepository {

    /** {@code PESSIMISTIC_WRITE} on the workforce row; the hiring requests are read under it. */
    Optional<Workforce> findByIdForUpdate(PlayerId playerId);

    /** Advisory xact lock {@code staff.workforce:<playerId>} guarding the first insert. */
    void lockFirstInsert(PlayerId playerId);

    /** Inserts a new workforce (the primary key is the backstop). */
    void insert(Workforce workforce);

    /** Saves a workforce loaded in this transaction and its hiring requests. */
    void save(Workforce workforce);

    /** Plain read. */
    Optional<Workforce> find(PlayerId playerId);

    /** Plain read of one hiring request of the player. */
    Optional<HiringRequest> findHiring(PlayerId playerId, UUID requestId);

    /** The player whose hiring sent {@code requestId} (plain read). */
    Optional<PlayerId> findPlayerByHiringRequestId(UUID requestId);

    /**
     * Hiring timeout claim: workforces with a {@code PAYMENT_PENDING} hiring requested at {@code cutoff} or earlier,
     * oldest first, at most {@code limit}, {@code FOR UPDATE SKIP LOCKED} on the workforce rows.
     */
    List<Workforce> findWithOverdueHiringForUpdateSkipLocked(Instant cutoff, int limit);

    /** Plain read of one training request of the player (round 12). */
    Optional<TrainingRequest> findTraining(PlayerId playerId, UUID requestId);

    /** The player whose training sent {@code requestId} (plain read; round 12). */
    Optional<PlayerId> findPlayerByTrainingRequestId(UUID requestId);

    /**
     * Training timeout claim (round 12, the second claim of {@code staff.hiring-timeout}): workforces with a
     * {@code PAYMENT_PENDING} training requested at {@code cutoff} or earlier, oldest first, at most {@code limit},
     * {@code FOR UPDATE SKIP LOCKED} on the workforce rows.
     */
    List<Workforce> findWithOverdueTrainingForUpdateSkipLocked(Instant cutoff, int limit);
}
