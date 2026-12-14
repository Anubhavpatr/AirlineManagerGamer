package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LoanChargeSpringDataRepository extends JpaRepository<LoanChargeJpaEntity, UUID> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO loan_charge (loan_id, player_id, weekly_payment, status, changed_at)"
            + " VALUES (:loanId, :playerId, :weeklyPayment, :status, :changedAt) ON CONFLICT (loan_id) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("loanId") UUID loanId, @Param("playerId") UUID playerId,
                       @Param("weeklyPayment") long weeklyPayment, @Param("status") String status,
                       @Param("changedAt") Instant changedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM LoanChargeJpaEntity l WHERE l.loanId = :loanId")
    Optional<LoanChargeJpaEntity> findByIdForUpdate(@Param("loanId") UUID loanId);

    List<LoanChargeJpaEntity> findByPlayerId(UUID playerId);
}
