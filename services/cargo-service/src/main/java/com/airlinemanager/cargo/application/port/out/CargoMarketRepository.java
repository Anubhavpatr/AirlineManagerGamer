package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Cargo markets, one per route of the Network context. */
public interface CargoMarketRepository {

    /** @return {@code false} if the route already has a market (or tombstone); nothing is written then */
    boolean insertIfAbsent(CargoMarket market);

    /** Locks the market's row ({@code PESSIMISTIC_WRITE}). */
    Optional<CargoMarket> findByIdForUpdate(RouteId routeId);

    /** Saves a changed market; its history only ever grows. */
    void save(CargoMarket market);

    /** The player's open markets, by {@code from}, then {@code to}. */
    List<CargoMarket> findOpenByPlayer(PlayerId playerId);

    /** The markets of these routes, closed ones too. */
    List<CargoMarket> findByIds(Collection<RouteId> routeIds);
}
