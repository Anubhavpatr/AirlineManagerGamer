package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface RouteReplicaSpringDataRepository extends JpaRepository<RouteReplicaJpaEntity, UUID> {

    /** {@code SELECT … FOR SHARE}. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT r FROM RouteReplicaJpaEntity r WHERE r.routeId = :id")
    Optional<RouteReplicaJpaEntity> findByIdForShare(@Param("id") UUID id);

    /** {@code SELECT … FOR UPDATE}. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RouteReplicaJpaEntity r WHERE r.routeId = :id")
    Optional<RouteReplicaJpaEntity> findByIdForUpdate(@Param("id") UUID id);
}
