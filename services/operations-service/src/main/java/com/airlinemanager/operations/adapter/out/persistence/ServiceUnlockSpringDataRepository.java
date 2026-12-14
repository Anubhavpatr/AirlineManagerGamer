package com.airlinemanager.operations.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface ServiceUnlockSpringDataRepository extends JpaRepository<ServiceUnlockJpaEntity, ServiceUnlockJpaEntity.Key> {

    /** Unlocks are never taken back: the first insert wins, a repeat changes nothing. */
    @Modifying
    @Query(value = "INSERT INTO service_unlock (player_id, service_id, side, research_id, completed_at)"
            + " VALUES (:playerId, :serviceId, :side, :researchId, :completedAt)"
            + " ON CONFLICT (player_id, service_id, side) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("serviceId") String serviceId,
                       @Param("side") String side, @Param("researchId") String researchId,
                       @Param("completedAt") Instant completedAt);

    @Query("SELECT u FROM ServiceUnlockJpaEntity u WHERE u.key.playerId = :playerId")
    List<ServiceUnlockJpaEntity> findByPlayer(@Param("playerId") UUID playerId);
}
