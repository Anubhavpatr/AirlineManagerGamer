package com.airlinemanager.banking.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface UnlockedBankSpringDataRepository extends JpaRepository<UnlockedBankJpaEntity, UnlockedBankJpaEntity.Key> {

    List<UnlockedBankJpaEntity> findByPlayerId(UUID playerId);

    /**
     * Native because a concurrent duplicate must not mark the transaction rollback-only (as a failed
     * {@code persist} would): the PK decides, the loser inserts nothing.
     */
    @Modifying
    @Query(value = "INSERT INTO unlocked_bank (player_id, bank_id, research_id, unlocked_at)"
            + " VALUES (:playerId, :bankId, :researchId, :unlockedAt) ON CONFLICT (player_id, bank_id) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("bankId") String bankId,
                       @Param("researchId") String researchId, @Param("unlockedAt") Instant unlockedAt);
}
