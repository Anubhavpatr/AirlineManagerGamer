package com.airlinemanager.cargo.adapter.out.persistence;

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

interface CargoRouteSpringDataRepository extends JpaRepository<CargoRouteJpaEntity, UUID> {

    /** Native so that a concurrent first insert does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO cargo_route (route_id, player_id, from_iata, to_iata, distance_km, from_market_size,"
            + " to_market_size, status, updated_at) VALUES (:routeId, :playerId, :fromIata, :toIata, :distanceKm,"
            + " :fromSize, :toSize, :status, :updatedAt) ON CONFLICT (route_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("routeId") UUID routeId, @Param("playerId") UUID playerId,
                       @Param("fromIata") String fromIata, @Param("toIata") String toIata,
                       @Param("distanceKm") long distanceKm, @Param("fromSize") int fromSize,
                       @Param("toSize") int toSize, @Param("status") String status,
                       @Param("updatedAt") Instant updatedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CargoRouteJpaEntity r WHERE r.routeId = :routeId")
    Optional<CargoRouteJpaEntity> findForUpdate(@Param("routeId") UUID routeId);

    @Query("SELECT r FROM CargoRouteJpaEntity r WHERE r.playerId = :playerId AND r.status = 'OPEN'"
            + " ORDER BY r.fromIata, r.toIata, r.routeId")
    List<CargoRouteJpaEntity> findOpenByPlayer(@Param("playerId") UUID playerId);
}
