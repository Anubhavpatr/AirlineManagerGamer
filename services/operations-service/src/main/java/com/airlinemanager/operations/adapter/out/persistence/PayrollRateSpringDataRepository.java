package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface PayrollRateSpringDataRepository extends JpaRepository<PayrollRateJpaEntity, UUID> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO payroll_rate (player_id, daily_payroll, changed_at)"
            + " VALUES (:playerId, :dailyPayroll, :changedAt) ON CONFLICT (player_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("playerId") UUID playerId, @Param("dailyPayroll") long dailyPayroll,
                       @Param("changedAt") Instant changedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PayrollRateJpaEntity p WHERE p.playerId = :playerId")
    Optional<PayrollRateJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);
}
