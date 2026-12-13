package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

interface SpendingLevelSpringDataRepository extends JpaRepository<SpendingLevelJpaEntity, SpendingLevelJpaEntity.Key> {

    @Query("SELECT s FROM SpendingLevelJpaEntity s WHERE s.key.playerId = :playerId"
            + " ORDER BY s.key.effectiveFrom DESC")
    List<SpendingLevelJpaEntity> findNewest(@Param("playerId") UUID playerId, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SpendingLevelJpaEntity s WHERE s.key.playerId = :playerId"
            + " ORDER BY s.key.effectiveFrom DESC")
    List<SpendingLevelJpaEntity> findNewestForUpdate(@Param("playerId") UUID playerId, Pageable page);

    @Query("SELECT s FROM SpendingLevelJpaEntity s WHERE s.key.playerId = :playerId"
            + " AND s.key.effectiveFrom <= :day ORDER BY s.key.effectiveFrom DESC")
    List<SpendingLevelJpaEntity> findInForceOn(@Param("playerId") UUID playerId, @Param("day") LocalDate day,
                                               Pageable page);
}
