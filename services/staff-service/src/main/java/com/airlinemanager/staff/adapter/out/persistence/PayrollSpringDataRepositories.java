package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.LockModeType;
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

/** Spring Data repositories of {@code payroll_cursor} and {@code payroll_day}. */
final class PayrollSpringDataRepositories {

    private PayrollSpringDataRepositories() {
    }

    interface Cursors extends JpaRepository<PayrollCursorJpaEntity, UUID> {

        /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
        @Modifying
        @Query(value = "INSERT INTO payroll_cursor (player_id, last_paid_game_day, carried_unpaid, updated_at)"
                + " VALUES (:playerId, :lastPaid, :carried, :updatedAt) ON CONFLICT (player_id) DO NOTHING",
                nativeQuery = true)
        int insertIfAbsent(@Param("playerId") UUID playerId, @Param("lastPaid") LocalDate lastPaid,
                           @Param("carried") long carried, @Param("updatedAt") Instant updatedAt);

        /** The payroll job's claim, keyset by player id (index {@code ix_payroll_cursor_due}). */
        @Query(value = "SELECT player_id FROM payroll_cursor"
                + " WHERE (last_paid_game_day IS NULL OR last_paid_game_day < :lastComplete) AND player_id > :after"
                + " ORDER BY player_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
        List<UUID> claimDueSkipLocked(@Param("after") UUID after, @Param("lastComplete") LocalDate lastComplete,
                                      @Param("limit") int limit);

        /** The payroll job's per-player mini transaction: held elsewhere = empty (ADR 0019). */
        @Query(value = "SELECT * FROM payroll_cursor WHERE player_id = :playerId FOR UPDATE SKIP LOCKED",
                nativeQuery = true)
        Optional<PayrollCursorJpaEntity> findForUpdateSkipLocked(@Param("playerId") UUID playerId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT c FROM PayrollCursorJpaEntity c WHERE c.playerId = :playerId")
        Optional<PayrollCursorJpaEntity> findForUpdate(@Param("playerId") UUID playerId);
    }

    interface Days extends JpaRepository<PayrollDayJpaEntity, PayrollDayJpaEntity.Key> {

        Optional<PayrollDayJpaEntity> findByRequestId(UUID requestId);

        /** A scalar read: no managed entity, so a later read under the cursor lock sees the current row. */
        @Query("SELECT d.playerId FROM PayrollDayJpaEntity d WHERE d.requestId = :requestId")
        Optional<UUID> findPlayerIdByRequestId(@Param("requestId") UUID requestId);
    }
}
