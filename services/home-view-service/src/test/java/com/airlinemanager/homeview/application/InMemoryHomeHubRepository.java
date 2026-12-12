package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.HomeHubRepository;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.HubProjection;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory {@link HomeHubRepository} for application tests without Spring. Stores state copies,
 * like the database, so a test sees only what was saved.
 */
public class InMemoryHomeHubRepository implements HomeHubRepository {

    public final Map<HubId, HubProjection> hubs = new LinkedHashMap<>();
    public final List<HubId> locks = new ArrayList<>();
    public int saves;

    @Override
    public Optional<HubProjection> findById(HubId hubId) {
        return Optional.ofNullable(hubs.get(hubId)).map(InMemoryHomeHubRepository::copy);
    }

    @Override
    public void lockForProjection(HubId hubId) {
        locks.add(hubId);
    }

    @Override
    public void save(HubProjection projection) {
        saves++;
        hubs.put(projection.hubId(), copy(projection));
    }

    @Override
    public List<HomeHub> findByPlayer(PlayerId playerId) {
        return hubs.values().stream()
                .filter(p -> p.hub().orElseThrow().playerId().equals(playerId))
                .sorted(Comparator.comparing((HubProjection p) -> p.eventAt().orElseThrow())
                        .thenComparing(p -> p.hub().orElseThrow().iata().code())
                        .thenComparing(p -> p.hubId().value()))
                .map(p -> p.hub().orElseThrow())
                .toList();
    }

    private static HubProjection copy(HubProjection p) {
        return HubProjection.restore(p.hub().orElseThrow(() -> new IllegalStateException("An unknown hub is never saved")),
                p.eventAt().orElseThrow());
    }
}
