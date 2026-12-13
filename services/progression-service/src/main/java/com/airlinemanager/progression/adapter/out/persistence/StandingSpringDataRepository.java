package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface StandingSpringDataRepository extends JpaRepository<StandingJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StandingJpaEntity s WHERE s.playerId = :playerId")
    Optional<StandingJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);

    @Query("SELECT DISTINCT d.playerId FROM StandingDayJpaEntity d WHERE d.gameDay BETWEEN :from AND :to")
    List<UUID> playersWithDayBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
