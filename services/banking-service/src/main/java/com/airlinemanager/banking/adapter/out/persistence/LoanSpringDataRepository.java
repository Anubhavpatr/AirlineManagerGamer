package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LoanSpringDataRepository extends JpaRepository<LoanJpaEntity, UUID> {

    /** {@code PESSIMISTIC_WRITE} on the loan row only (children are read lazily under it). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM LoanJpaEntity l WHERE l.loanId = :loanId")
    Optional<LoanJpaEntity> findByIdForUpdate(@Param("loanId") UUID loanId);

    /** The installment job's per-loan mini transaction: held elsewhere = empty (ADR 0019). */
    @Query(value = "SELECT * FROM loan WHERE loan_id = :loanId FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<LoanJpaEntity> findByIdForUpdateSkipLocked(@Param("loanId") UUID loanId);

    List<LoanJpaEntity> findByPlayerIdOrderByRequestedAtDescLoanIdDesc(UUID playerId);

    /** Installment job claim, keyset by loan id (index {@code ix_loan_due}). */
    @Query(value = "SELECT loan_id FROM loan WHERE status = 'ACTIVE' AND pending_request_id IS NULL"
            + " AND next_attempt_at <= :gameNow AND loan_id > :after ORDER BY loan_id LIMIT :limit"
            + " FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<UUID> claimDueSkipLocked(@Param("after") UUID after, @Param("gameNow") Instant gameNow,
                                  @Param("limit") int limit);

    /** Payment timeout claim (index {@code ix_loan_pending}). */
    @Query(value = "SELECT * FROM loan WHERE pending_request_id IS NOT NULL AND pending_since <= :cutoff"
            + " AND (pending_kind <> 'DISBURSEMENT' OR disbursement_resends < :maxResends)"
            + " ORDER BY pending_since, loan_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<LoanJpaEntity> findPaymentOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff,
                                                              @Param("maxResends") int maxResends,
                                                              @Param("limit") int limit);
}
