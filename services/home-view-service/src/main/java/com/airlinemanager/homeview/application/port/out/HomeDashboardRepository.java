package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

public interface HomeDashboardRepository {

    Optional<HomeDashboard> findById(PlayerId playerId);

    /**
     * Pessimistic lock on one player's dashboard, held until the transaction ends (ADR 0001).
     * Player and wallet events for the same player are consumed in parallel and may arrive before
     * the row exists, so the lock is an advisory lock on the player id, not a row lock.
     */
    void lockForProjection(PlayerId playerId);

    HomeDashboard save(HomeDashboard dashboard);
}
