package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface AircraftSpringDataRepository extends JpaRepository<AircraftJpaEntity, UUID> {

    /**
     * {@code SELECT … FOR UPDATE} on the aircraft row only: the row stays locked until the transaction
     * ends (ADR 0001). Money requests load lazily afterwards (a fetch join cannot be locked).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AircraftJpaEntity a WHERE a.aircraftId = :id")
    Optional<AircraftJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    /** {@code SELECT … FOR UPDATE SKIP LOCKED}: empty if another transaction holds the row (ADR 0019). */
    @Query(value = "SELECT * FROM aircraft WHERE aircraft_id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<AircraftJpaEntity> findByIdForUpdateSkipLocked(@Param("id") UUID id);

    /**
     * Claim for the payment timeout job: aircraft with a pending money request made at or before
     * {@code cutoff}, oldest first, {@code FOR UPDATE OF a SKIP LOCKED} (only the aircraft row is
     * locked; at most one request per aircraft is pending, so no duplicates).
     */
    @Query(value = "SELECT a.* FROM aircraft a JOIN aircraft_money_request r ON r.aircraft_id = a.aircraft_id"
            + " WHERE r.state = 'PENDING' AND r.requested_at <= :cutoff"
            + " ORDER BY r.requested_at, a.aircraft_id LIMIT :limit FOR UPDATE OF a SKIP LOCKED", nativeQuery = true)
    List<AircraftJpaEntity> findOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff, @Param("limit") int limit);

    /**
     * Claim for the delivery job (ADR 0020): aircraft {@code IN_DELIVERY} due at or before {@code now},
     * earliest due first, {@code FOR UPDATE SKIP LOCKED} (index {@code ix_aircraft_delivery_due}).
     */
    @Query(value = "SELECT * FROM aircraft WHERE status = 'IN_DELIVERY' AND delivery_due_at <= :now"
            + " ORDER BY delivery_due_at, aircraft_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<AircraftJpaEntity> findDeliveryDueForUpdateSkipLocked(@Param("now") Instant now, @Param("limit") int limit);

    /** Without a lock, with the money requests and departures fetched: usable outside a transaction. */
    @EntityGraph(attributePaths = {"requests", "departures"})
    @Query("SELECT a FROM AircraftJpaEntity a WHERE a.aircraftId = :id")
    Optional<AircraftJpaEntity> findWithRequestsById(@Param("id") UUID id);

    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a JOIN a.requests r WHERE r.requestId = :requestId")
    Optional<UUID> findIdByRequestId(@Param("requestId") UUID requestId);

    @EntityGraph(attributePaths = {"requests", "departures"})
    List<AircraftJpaEntity> findByPlayerIdOrderByOrderedAtDescAircraftIdAsc(UUID playerId);

    boolean existsByPlayerIdAndRegistration(UUID playerId, String registration);

    /** At most one request per aircraft is pending, so no DISTINCT is needed. */
    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a JOIN a.requests r WHERE r.state = 'PENDING'"
            + " AND r.requestedAt <= :cutoff ORDER BY r.requestedAt, a.aircraftId")
    List<UUID> findIdsWithPendingRequestAtOrBefore(@Param("cutoff") Instant cutoff, Pageable page);

    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a WHERE a.routeId = :routeId ORDER BY a.aircraftId")
    List<UUID> findIdsByRouteId(@Param("routeId") UUID routeId);

    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a WHERE a.routeId IS NOT NULL ORDER BY a.aircraftId")
    List<UUID> findAssignedIds(Pageable page);

    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a WHERE a.routeId IS NOT NULL AND a.aircraftId > :after"
            + " ORDER BY a.aircraftId")
    List<UUID> findAssignedIdsAfter(@Param("after") UUID after, Pageable page);
}
