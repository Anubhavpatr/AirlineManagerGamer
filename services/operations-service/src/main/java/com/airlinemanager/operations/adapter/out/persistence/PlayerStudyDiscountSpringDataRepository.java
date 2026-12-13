package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface PlayerStudyDiscountSpringDataRepository extends JpaRepository<PlayerStudyDiscountJpaEntity, UUID> {

    /**
     * The player's first row, native so that a concurrent first insert does not mark the transaction
     * rollback-only (as a failed {@code persist} would): the PK decides, the loser inserts nothing.
     */
    @Modifying
    @Query(value = "INSERT INTO player_study_discount (player_id, audit_percent, simulation_percent, updated_at)"
            + " VALUES (:playerId, 0, 0, :now) ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM PlayerStudyDiscountJpaEntity d WHERE d.playerId = :playerId")
    Optional<PlayerStudyDiscountJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);
}
