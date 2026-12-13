package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;

/** {@link ModelUnlocks} on {@code player_unlocked_model} (round 8, ADR 0028). Plain reads, idempotent inserts. */
@Repository
class ModelUnlocksPersistenceAdapter implements ModelUnlocks {

    private final PlayerUnlockedModelSpringDataRepository repository;

    ModelUnlocksPersistenceAdapter(PlayerUnlockedModelSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<AircraftModelId> unlockedBy(PlayerId playerId) {
        return repository.findByPlayerId(playerId.value()).stream()
                .map(e -> new AircraftModelId(e.getModelId()))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean unlock(PlayerId playerId, AircraftModelId modelId, String researchId, Instant unlockedAt) {
        return repository.insertIfAbsent(playerId.value(), modelId.code(), researchId, unlockedAt) == 1;
    }
}
