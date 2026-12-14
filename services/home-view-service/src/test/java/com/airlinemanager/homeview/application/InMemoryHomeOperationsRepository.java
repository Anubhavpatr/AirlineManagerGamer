package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.HomeOperationsRepository;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** In-memory {@link HomeOperationsRepository}: stores copies, like the database. */
public class InMemoryHomeOperationsRepository implements HomeOperationsRepository {

    public final Map<PlayerId, HomeOperations> rows = new LinkedHashMap<>();
    public final List<PlayerId> locks = new ArrayList<>();
    public int saves;

    @Override
    public Optional<HomeOperations> findById(PlayerId playerId) {
        return Optional.ofNullable(rows.get(playerId)).map(InMemoryHomeOperationsRepository::copy);
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        locks.add(playerId);
    }

    @Override
    public void save(HomeOperations operations) {
        saves++;
        rows.put(operations.playerId(), copy(operations));
    }

    private static HomeOperations copy(HomeOperations o) {
        return HomeOperations.restore(o.playerId(), o.gameDay().orElseThrow(), o.revenue().orElse(null),
                o.costs().orElse(null), o.profit(), o.isUnpaid(), o.eventAt().orElseThrow(), o.lastSevenDays());
    }
}
