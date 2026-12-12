package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface MarketStudySpringDataRepository extends JpaRepository<MarketStudyJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM MarketStudyJpaEntity s WHERE s.debitRequestId = :requestId")
    Optional<MarketStudyJpaEntity> findByDebitRequestIdForUpdate(@Param("requestId") UUID requestId);

    /** Claim for the study timeout job: {@code FOR UPDATE SKIP LOCKED} (ADR 0019). */
    @Query(value = "SELECT * FROM market_study WHERE status = 'PENDING_PAYMENT' AND requested_at <= :cutoff"
            + " ORDER BY requested_at, study_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<MarketStudyJpaEntity> findOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
