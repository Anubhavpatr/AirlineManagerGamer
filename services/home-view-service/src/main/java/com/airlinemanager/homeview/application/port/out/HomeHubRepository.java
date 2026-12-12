package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.HubProjection;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.List;
import java.util.Optional;

/** The projected hubs. */
public interface HomeHubRepository {

    /** Empty if nothing was projected for this hub yet. */
    Optional<HubProjection> findById(HubId hubId);

    /**
     * Pessimistic lock on one hub, held until the transaction ends (ADR 0001). The hub may have no
     * row yet, so the lock is an advisory lock on the hub id.
     */
    void lockForProjection(HubId hubId);

    /** Inserts or replaces the hub. */
    void save(HubProjection projection);

    /** Ordered by the time the hub was opened, then IATA code, then id. */
    List<HomeHub> findByPlayer(PlayerId playerId);
}
