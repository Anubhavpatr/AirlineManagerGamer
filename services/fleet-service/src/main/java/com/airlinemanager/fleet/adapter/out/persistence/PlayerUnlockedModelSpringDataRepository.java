package com.airlinemanager.fleet.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface PlayerUnlockedModelSpringDataRepository
        extends JpaRepository<PlayerUnlockedModelJpaEntity, PlayerUnlockedModelJpaEntity.Key> {

    List<PlayerUnlockedModelJpaEntity> findByPlayerId(UUID playerId);

    /**
     * Native because a concurrent duplicate must not mark the transaction rollback-only (as a failed
     * {@code persist} would): the PK decides, the loser inserts nothing.
     */
    @Modifying
    @Query(value = "INSERT INTO player_unlocked_model (player_id, model_id, research_id, unlocked_at)"
            + " VALUES (:playerId, :modelId, :researchId, :unlockedAt) ON CONFLICT (player_id, model_id) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("modelId") String modelId,
                       @Param("researchId") String researchId, @Param("unlockedAt") Instant unlockedAt);
}
