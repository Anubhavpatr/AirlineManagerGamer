package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface PurchaseDiscountCapSpringDataRepository extends JpaRepository<PurchaseDiscountCapJpaEntity, UUID> {

    /**
     * The player's first row with the base cap, native so that a concurrent first insert does not mark the
     * transaction rollback-only (as a failed {@code persist} would): the PK decides, the loser inserts nothing.
     */
    @Modifying
    @Query(value = "INSERT INTO purchase_discount_cap (player_id, cap_bp, completed_at)"
            + " VALUES (:playerId, :capBp, NULL) ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("capBp") int capBp);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PurchaseDiscountCapJpaEntity c WHERE c.playerId = :playerId")
    Optional<PurchaseDiscountCapJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);
}
