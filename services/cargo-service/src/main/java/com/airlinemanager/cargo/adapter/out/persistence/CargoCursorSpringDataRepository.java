package com.airlinemanager.cargo.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface CargoCursorSpringDataRepository extends JpaRepository<CargoCursorJpaEntity, UUID> {

    @Modifying
    @Query(value = "INSERT INTO cargo_cursor (player_id, next_game_day, updated_at)"
            + " VALUES (:playerId, :nextGameDay, :updatedAt) ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("nextGameDay") LocalDate nextGameDay,
                       @Param("updatedAt") Instant updatedAt);

    /** The settlement job's claim, keyset by player id (index {@code ix_cargo_cursor_due}). */
    @Query(value = "SELECT player_id FROM cargo_cursor WHERE next_game_day <= :lastComplete AND player_id > :after"
            + " ORDER BY player_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<UUID> claimDueSkipLocked(@Param("after") UUID after, @Param("lastComplete") LocalDate lastComplete,
                                  @Param("limit") int limit);

    /** The settlement's per-player mini transaction: held elsewhere = empty (ADR 0019). */
    @Query(value = "SELECT * FROM cargo_cursor WHERE player_id = :playerId FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<CargoCursorJpaEntity> findForUpdateSkipLocked(@Param("playerId") UUID playerId);
}
