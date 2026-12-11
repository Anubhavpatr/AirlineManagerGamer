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

    /** Without a lock, with the money requests fetched: usable outside a transaction. */
    @EntityGraph(attributePaths = "requests")
    @Query("SELECT a FROM AircraftJpaEntity a WHERE a.aircraftId = :id")
    Optional<AircraftJpaEntity> findWithRequestsById(@Param("id") UUID id);

    @Query("SELECT a.aircraftId FROM AircraftJpaEntity a JOIN a.requests r WHERE r.requestId = :requestId")
    Optional<UUID> findIdByRequestId(@Param("requestId") UUID requestId);

    @EntityGraph(attributePaths = "requests")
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
