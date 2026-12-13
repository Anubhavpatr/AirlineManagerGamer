package com.airlinemanager.progression.application.port.out;

import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Standing;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Standings and their recorded days. */
public interface StandingRepository {

    /** The standing with its row locked ({@code PESSIMISTIC_WRITE}). */
    Optional<Standing> findByIdForUpdate(PlayerId playerId);

    /** Advisory xact lock {@code progression.standing:<playerId>} guarding the first insert. */
    void lockFirstInsert(PlayerId playerId);

    /** Inserts or replaces the standing and its days (days no longer in the aggregate are deleted). */
    void save(Standing standing);

    Optional<Standing> find(PlayerId playerId);

    /** Every standing with a stored day in {@code from..to} (the ranking candidates of a day), no lock. */
    List<Standing> withDayBetween(LocalDate from, LocalDate to);
}
