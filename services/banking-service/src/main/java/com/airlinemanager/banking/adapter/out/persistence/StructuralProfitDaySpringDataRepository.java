package com.airlinemanager.banking.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.UUID;

interface StructuralProfitDaySpringDataRepository
        extends JpaRepository<StructuralProfitDayJpaEntity, StructuralProfitDayJpaEntity.Key> {

    /** Native: a concurrent duplicate inserts nothing and leaves the transaction usable; the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO structural_profit_day (player_id, game_day, structural_profit)"
            + " VALUES (:playerId, :gameDay, :profit) ON CONFLICT (player_id, game_day) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("gameDay") LocalDate gameDay,
                       @Param("profit") long profit);

    boolean existsByPlayerIdAndGameDayBetween(UUID playerId, LocalDate from, LocalDate to);
}
