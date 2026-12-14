package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface CreditRatingSpringDataRepository extends JpaRepository<CreditRatingJpaEntity, UUID> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO credit_rating (player_id, score, updated_at) VALUES (:playerId, :score, :now)"
            + " ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("score") int score, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CreditRatingJpaEntity r WHERE r.playerId = :playerId")
    Optional<CreditRatingJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);
}
