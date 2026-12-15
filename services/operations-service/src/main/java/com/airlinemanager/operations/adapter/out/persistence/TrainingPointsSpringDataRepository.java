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

interface TrainingPointsSpringDataRepository
        extends JpaRepository<TrainingPointsJpaEntity, TrainingPointsJpaEntity.Key> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO training_points_history (player_id, effective_from_game_day, value_for_money, comfort,"
            + " reliability, onboard_experience, extras, safety, changed_at) VALUES (:playerId, :day, :valueForMoney,"
            + " :comfort, :reliability, :onboardExperience, :extras, :safety, :changedAt)"
            + " ON CONFLICT (player_id, effective_from_game_day) DO NOTHING", nativeQuery = true)
    @SuppressWarnings("java:S107")
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("day") LocalDate day,
                       @Param("valueForMoney") int valueForMoney, @Param("comfort") int comfort,
                       @Param("reliability") int reliability, @Param("onboardExperience") int onboardExperience,
                       @Param("extras") int extras, @Param("safety") int safety,
                       @Param("changedAt") Instant changedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TrainingPointsJpaEntity t WHERE t.key.playerId = :playerId AND t.key.effectiveFrom = :day")
    Optional<TrainingPointsJpaEntity> findForUpdate(@Param("playerId") UUID playerId, @Param("day") LocalDate day);

    /** The rows in force on {@code day}, newest first (the caller takes the first). */
    @Query("SELECT t FROM TrainingPointsJpaEntity t WHERE t.key.playerId = :playerId AND t.key.effectiveFrom <= :day"
            + " ORDER BY t.key.effectiveFrom DESC")
    List<TrainingPointsJpaEntity> findInForceOn(@Param("playerId") UUID playerId, @Param("day") LocalDate day,
                                                Pageable page);
}
