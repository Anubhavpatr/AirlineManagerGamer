package com.airlinemanager.network.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface RouteAuditSpringDataRepository extends JpaRepository<RouteAuditJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM RouteAuditJpaEntity a WHERE a.auditId = :id")
    Optional<RouteAuditJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM RouteAuditJpaEntity a WHERE a.debitRequestId = :requestId")
    Optional<RouteAuditJpaEntity> findByDebitRequestIdForUpdate(@Param("requestId") UUID requestId);

    List<RouteAuditJpaEntity> findByPlayerIdOrderByRequestedAtDescAuditIdAsc(UUID playerId);

    @Query("SELECT a.auditId FROM RouteAuditJpaEntity a WHERE a.status = :status AND a.requestedAt <= :cutoff"
            + " ORDER BY a.requestedAt, a.auditId")
    List<UUID> findIdsByStatusRequestedAtOrBefore(@Param("status") String status, @Param("cutoff") Instant cutoff,
                                                  Pageable page);
}
