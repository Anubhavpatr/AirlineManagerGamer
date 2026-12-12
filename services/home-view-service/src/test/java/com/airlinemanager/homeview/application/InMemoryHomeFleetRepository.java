package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.HomeFleetRepository;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** In-memory {@link HomeFleetRepository}: stores copies, like the database. */
public class InMemoryHomeFleetRepository implements HomeFleetRepository {

    public final Map<PlayerId, HomeFleet> fleets = new LinkedHashMap<>();
    public final List<PlayerId> locks = new ArrayList<>();
    public int saves;

    @Override
    public Optional<HomeFleet> findById(PlayerId playerId) {
        return Optional.ofNullable(fleets.get(playerId)).map(InMemoryHomeFleetRepository::copy);
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        locks.add(playerId);
    }

    @Override
    public void save(HomeFleet fleet) {
        saves++;
        fleets.put(fleet.playerId(), copy(fleet));
    }

    private static HomeFleet copy(HomeFleet f) {
        return HomeFleet.restore(f.playerId(), f.aircraftCount(), f.unassignedCount(), f.onOrderCount(),
                f.eventAt().orElseThrow());
    }
}
