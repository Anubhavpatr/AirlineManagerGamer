package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DemandPenaltySpringDataRepository extends JpaRepository<DemandPenaltyJpaEntity, DemandPenaltyJpaEntity.Key> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO cargo_demand_penalty_history (player_id, effective_from_game_day, penalty_bp, changed_at)"
            + " VALUES (:playerId, :day, :penaltyBp, :changedAt)"
            + " ON CONFLICT (player_id, effective_from_game_day) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("day") LocalDate day,
                       @Param("penaltyBp") int penaltyBp, @Param("changedAt") Instant changedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM DemandPenaltyJpaEntity p WHERE p.key.playerId = :playerId AND p.key.effectiveFrom = :day")
    Optional<DemandPenaltyJpaEntity> findForUpdate(@Param("playerId") UUID playerId, @Param("day") LocalDate day);

    /** The rows in force on {@code day}, newest first (the caller takes the first). */
    @Query("SELECT p FROM DemandPenaltyJpaEntity p WHERE p.key.playerId = :playerId AND p.key.effectiveFrom <= :day"
            + " ORDER BY p.key.effectiveFrom DESC")
    List<DemandPenaltyJpaEntity> findInForceOn(@Param("playerId") UUID playerId, @Param("day") LocalDate day,
                                               Pageable page);
}
