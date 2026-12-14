package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

/** The projected standing block, one row per player plus its recent positions (ADR 0031). */
public interface HomeStandingRepository {

    Optional<HomeStanding> findById(PlayerId playerId);

    /** Advisory xact lock {@code home.standing:<playerId>} (the row may not exist yet). */
    void lockForProjection(PlayerId playerId);

    void save(HomeStanding standing);
}
