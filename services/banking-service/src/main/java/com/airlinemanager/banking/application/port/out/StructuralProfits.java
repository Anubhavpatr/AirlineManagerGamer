package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.Optional;

/** Replica of operations' daily structural profits (row {@code structural_profit_day}). */
public interface StructuralProfits {

    /**
     * {@code INSERT … ON CONFLICT (player_id, game_day) DO NOTHING}: a day's first result is kept.
     *
     * @return {@code true} if the row was new
     */
    boolean insertIfAbsent(PlayerId playerId, LocalDate gameDay, long structuralProfit);

    Optional<Long> find(PlayerId playerId, LocalDate gameDay);

    /** Whether any day in {@code from..to} (inclusive) has a structural profit of the player. */
    boolean anyBetween(PlayerId playerId, LocalDate from, LocalDate to);
}
