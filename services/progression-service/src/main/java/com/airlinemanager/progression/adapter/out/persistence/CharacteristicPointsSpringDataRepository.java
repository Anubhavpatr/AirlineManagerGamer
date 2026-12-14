package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface CharacteristicPointsSpringDataRepository extends JpaRepository<CharacteristicPointsJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CharacteristicPointsJpaEntity p WHERE p.playerId = :playerId")
    Optional<CharacteristicPointsJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);

    /** Native so that a second grant of a research does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO characteristic_grant (player_id, research_id, points, granted_at)"
            + " VALUES (:playerId, :researchId, :points, :grantedAt) ON CONFLICT (player_id, research_id) DO NOTHING",
            nativeQuery = true)
    int insertGrantIfAbsent(@Param("playerId") UUID playerId, @Param("researchId") String researchId,
                            @Param("points") long points, @Param("grantedAt") Instant grantedAt);
}
