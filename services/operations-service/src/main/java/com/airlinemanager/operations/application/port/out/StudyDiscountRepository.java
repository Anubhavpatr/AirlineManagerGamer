package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.StudyDiscounts;

import java.util.Optional;

/** {@code player_study_discount}: each player's research discounts on studies (round 8, ADR 0028). */
public interface StudyDiscountRepository {

    /** Plain read (no lock): the fee of a new study. */
    Optional<StudyDiscounts> find(PlayerId playerId);

    /**
     * The player's row under {@code PESSIMISTIC_WRITE}, inserted first if absent ({@code INSERT … ON CONFLICT DO
     * NOTHING}, so two first events never collide). Must run in the caller's transaction.
     */
    StudyDiscounts lockOrCreate(PlayerId playerId);

    void save(StudyDiscounts discounts);
}
