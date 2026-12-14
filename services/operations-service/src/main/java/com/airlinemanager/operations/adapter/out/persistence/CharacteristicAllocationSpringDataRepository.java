package com.airlinemanager.operations.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface CharacteristicAllocationSpringDataRepository
        extends JpaRepository<CharacteristicAllocationJpaEntity, CharacteristicAllocationJpaEntity.Key> {

    /** Compare-and-set (ADR 0019 R1): the larger total wins; returns 1 if the row was inserted or raised. */
    @Modifying
    @Query(value = "INSERT INTO characteristic_allocation (player_id, characteristic, total, allocated_at)"
            + " VALUES (:playerId, :characteristic, :total, :allocatedAt)"
            + " ON CONFLICT (player_id, characteristic) DO UPDATE SET total = EXCLUDED.total,"
            + " allocated_at = EXCLUDED.allocated_at WHERE characteristic_allocation.total < EXCLUDED.total",
            nativeQuery = true)
    int raise(@Param("playerId") UUID playerId, @Param("characteristic") String characteristic,
              @Param("total") int total, @Param("allocatedAt") Instant allocatedAt);

    @Query("SELECT a FROM CharacteristicAllocationJpaEntity a WHERE a.key.playerId = :playerId")
    List<CharacteristicAllocationJpaEntity> findByPlayer(@Param("playerId") UUID playerId);
}
