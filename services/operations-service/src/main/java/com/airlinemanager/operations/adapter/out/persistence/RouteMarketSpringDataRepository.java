package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface RouteMarketSpringDataRepository extends JpaRepository<RouteMarketJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM RouteMarketJpaEntity m WHERE m.routeId = :id")
    Optional<RouteMarketJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    List<RouteMarketJpaEntity> findByPlayerIdAndStatusOrderByOpenedAtGameAscRouteIdAsc(UUID playerId, String status);
}
