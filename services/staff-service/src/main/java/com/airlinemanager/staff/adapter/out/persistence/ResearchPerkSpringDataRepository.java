package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface ResearchPerkSpringDataRepository extends JpaRepository<ResearchPerkJpaEntity, UUID> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO research_perk (player_id, hiring_discount_percent, training_discount_percent,"
            + " manager_cover_bonus, updated_at) VALUES (:playerId, :hiring, :training, :cover, :updatedAt)"
            + " ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("hiring") int hiring, @Param("training") int training,
                       @Param("cover") int cover, @Param("updatedAt") Instant updatedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ResearchPerkJpaEntity p WHERE p.playerId = :playerId")
    Optional<ResearchPerkJpaEntity> findForUpdate(@Param("playerId") UUID playerId);
}
