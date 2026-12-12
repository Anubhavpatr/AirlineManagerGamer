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

interface RouteSpringDataRepository extends JpaRepository<RouteJpaEntity, UUID> {

    /** {@code SELECT … FOR UPDATE}: the row stays locked until the transaction ends (ADR 0001). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RouteJpaEntity r WHERE r.routeId = :id")
    Optional<RouteJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RouteJpaEntity r WHERE r.debitRequestId = :requestId")
    Optional<RouteJpaEntity> findByDebitRequestIdForUpdate(@Param("requestId") UUID requestId);

    boolean existsByPlayerIdAndPairFirstAndPairSecondAndStatusIn(UUID playerId, String pairFirst, String pairSecond,
                                                                 Collection<String> statuses);

    List<RouteJpaEntity> findByPlayerIdOrderByRequestedAtDescRouteIdAsc(UUID playerId);

    long countByHubIdAndStatusIn(UUID hubId, Collection<String> statuses);

    /** Per hub of the player: [hubId, count, sum of distance] of its routes in {@code status}. */
    @Query("SELECT r.hubId, COUNT(r), COALESCE(SUM(r.distanceKm), 0) FROM RouteJpaEntity r"
            + " WHERE r.playerId = :playerId AND r.hubId IS NOT NULL AND r.status = :status GROUP BY r.hubId")
    List<Object[]> statsByHub(@Param("playerId") UUID playerId, @Param("status") String status);

    @Query("SELECT r.routeId FROM RouteJpaEntity r WHERE r.status = :status AND r.requestedAt <= :cutoff"
            + " ORDER BY r.requestedAt, r.routeId")
    List<UUID> findIdsByStatusRequestedAtOrBefore(@Param("status") String status, @Param("cutoff") Instant cutoff,
                                                  Pageable page);

    /** Claim for the payment timeout job: {@code FOR UPDATE SKIP LOCKED} (ADR 0019). */
    @Query(value = "SELECT * FROM route WHERE status = 'PENDING_PAYMENT' AND requested_at <= :cutoff"
            + " ORDER BY requested_at, route_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<RouteJpaEntity> findOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
