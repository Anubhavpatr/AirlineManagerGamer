package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeHubRepository;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.HubProjection;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Opened hubs in {@code home_hub} (ADR 0014). */
@Repository
class HomeHubPersistenceAdapter implements HomeHubRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.hub";

    private final HomeHubSpringDataRepository hubs;
    private final EntityManager entityManager;

    HomeHubPersistenceAdapter(HomeHubSpringDataRepository hubs, EntityManager entityManager) {
        this.hubs = hubs;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<HubProjection> findById(HubId hubId) {
        return hubs.findById(hubId.value()).map(e -> HubProjection.restore(toDomain(e), e.getEventAt()));
    }

    @Override
    public void lockForProjection(HubId hubId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, hubId.toString()));
    }

    @Override
    public void save(HubProjection projection) {
        HomeHub hub = projection.hub().orElseThrow(
                () -> new IllegalStateException("Nothing to save for unknown hub " + projection.hubId()));
        UUID id = hub.id().value();
        HomeHubJpaEntity entity = hubs.findById(id).orElseGet(() -> HomeHubJpaEntity.newRow(id));
        entity.apply(hub.playerId().value(), hub.iata().code(), hub.position().lat(), hub.position().lon(),
                projection.eventAt().orElseThrow());
        hubs.saveAndFlush(entity);
    }

    @Override
    public List<HomeHub> findByPlayer(PlayerId playerId) {
        return hubs.findByPlayerIdOrderByEventAtAscIataAscHubIdAsc(playerId.value()).stream()
                .map(HomeHubPersistenceAdapter::toDomain)
                .toList();
    }

    private static HomeHub toDomain(HomeHubJpaEntity e) {
        return new HomeHub(new HubId(e.getId()), new PlayerId(e.getPlayerId()), new Iata(e.getIata()),
                new Coordinates(e.getLatitude(), e.getLongitude()));
    }
}
