package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LabConversionSpringDataRepository extends JpaRepository<LabConversionJpaEntity, UUID> {

    @Query("SELECT count(c) > 0 FROM LabConversionJpaEntity c WHERE c.playerId = :playerId AND c.gameDay = :day"
            + " AND c.status <> 'CANCELLED'")
    boolean existsLive(@Param("playerId") UUID playerId, @Param("day") LocalDate day);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM LabConversionJpaEntity c WHERE c.debitRequestId = :requestId OR c.creditRequestId = :requestId")
    Optional<LabConversionJpaEntity> findByRequestIdForUpdate(@Param("requestId") UUID requestId);

    /** Claim of job {@code research.payment-timeout} for Lab conversions: {@code FOR UPDATE SKIP LOCKED} (ADR 0019). */
    @Query(value = "SELECT * FROM lab_conversion WHERE status = 'PAYMENT_PENDING' AND requested_at <= :cutoff"
            + " AND conversion_id > :after ORDER BY conversion_id LIMIT :limit FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<LabConversionJpaEntity> claimOverdueSkipLocked(@Param("after") UUID after, @Param("cutoff") Instant cutoff,
                                                        @Param("limit") int limit);

    @Query(value = "SELECT * FROM lab_conversion WHERE conversion_id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<LabConversionJpaEntity> findForUpdateSkipLocked(@Param("id") UUID id);
}
