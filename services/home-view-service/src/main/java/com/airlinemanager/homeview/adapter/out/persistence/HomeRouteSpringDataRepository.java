package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface HomeRouteSpringDataRepository extends JpaRepository<HomeRouteJpaEntity, UUID> {

    List<HomeRouteJpaEntity> findByPlayerIdOrderByFromIataAscToIataAscRouteIdAsc(UUID playerId);
}
