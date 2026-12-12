package com.airlinemanager.network.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface HubSpringDataRepository extends JpaRepository<HubJpaEntity, UUID> {

    /** {@code SELECT … FOR UPDATE}: the row stays locked until the transaction ends (ADR 0001). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HubJpaEntity h WHERE h.hubId = :id")
    Optional<HubJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HubJpaEntity h WHERE h.debitRequestId = :requestId")
    Optional<HubJpaEntity> findByDebitRequestIdForUpdate(@Param("requestId") UUID requestId);

    boolean existsByPlayerIdAndIataAndStatusIn(UUID playerId, String iata, Collection<String> statuses);

    long countByPlayerIdAndStatusIn(UUID playerId, Collection<String> statuses);

    Optional<HubJpaEntity> findFirstByPlayerIdAndIataAndStatus(UUID playerId, String iata, String status);

    List<HubJpaEntity> findByPlayerIdOrderByRequestedAtAscHubIdAsc(UUID playerId);

    @Query("SELECT h.hubId FROM HubJpaEntity h WHERE h.status = :status AND h.requestedAt <= :cutoff"
            + " ORDER BY h.requestedAt, h.hubId")
    List<UUID> findIdsByStatusRequestedAtOrBefore(@Param("status") String status, @Param("cutoff") Instant cutoff,
                                                  Pageable page);

    /** Claim for the payment timeout job: {@code FOR UPDATE SKIP LOCKED} (ADR 0019). */
    @Query(value = "SELECT * FROM hub WHERE status = 'PENDING_PAYMENT' AND requested_at <= :cutoff"
            + " ORDER BY requested_at, hub_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<HubJpaEntity> findOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
