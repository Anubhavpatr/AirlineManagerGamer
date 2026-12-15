package com.airlinemanager.cargo.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

interface CargoUnlockSpringDataRepository extends JpaRepository<CargoUnlockJpaEntity, CargoUnlockJpaEntity.Key> {

    @Modifying
    @Query(value = "INSERT INTO cargo_unlock (player_id, ref, research_id, completed_at)"
            + " VALUES (:playerId, :ref, :researchId, :completedAt) ON CONFLICT (player_id, ref) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("ref") String ref,
                       @Param("researchId") String researchId, @Param("completedAt") Instant completedAt);

    @Query("SELECT u.ref FROM CargoUnlockJpaEntity u WHERE u.playerId = :playerId")
    Set<String> findRefs(@Param("playerId") UUID playerId);
}
