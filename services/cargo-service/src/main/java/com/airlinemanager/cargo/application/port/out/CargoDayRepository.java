package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.PlayerId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Settled cargo days. */
public interface CargoDayRepository {

    /** The primary key {@code (player_id, game_day)} is the backstop against settling a day twice. */
    void insert(CargoDay day);

    /** Locks the day that sent this wallet request ({@code PESSIMISTIC_WRITE}); empty for other askers' requests. */
    Optional<CargoDay> findByRequestIdForUpdate(UUID requestId);

    /** Saves the day's status. */
    void save(CargoDay day);

    /** The player's newest {@code limit} days, newest first. */
    List<CargoDay> findLatest(PlayerId playerId, int limit);
}
