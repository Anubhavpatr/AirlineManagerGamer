package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SettlementCursorSpringDataRepository extends JpaRepository<SettlementCursorJpaEntity, UUID> {

    /**
     * Claim of the settlement job: due players after {@code after} in id order, {@code FOR UPDATE SKIP LOCKED}
     * (ADR 0019). Native: JPQL has no {@code SKIP LOCKED}.
     */
    @Query(value = "SELECT * FROM settlement_cursor WHERE last_settled_game_day < :lastComplete AND player_id > :after"
            + " ORDER BY player_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<SettlementCursorJpaEntity> claimDueSkipLocked(@Param("after") UUID after,
                                                       @Param("lastComplete") LocalDate lastComplete,
                                                       @Param("limit") int limit);

    /** One player's cursor, or nothing if another transaction holds it. Native for {@code SKIP LOCKED}. */
    @Query(value = "SELECT * FROM settlement_cursor WHERE player_id = :playerId FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<SettlementCursorJpaEntity> findForUpdateSkipLocked(@Param("playerId") UUID playerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM SettlementCursorJpaEntity c WHERE c.playerId = :playerId")
    Optional<SettlementCursorJpaEntity> findForUpdate(@Param("playerId") UUID playerId);
}
