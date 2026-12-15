package com.airlinemanager.cargo.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface CargoRatePeriodSpringDataRepository
        extends JpaRepository<CargoRatePeriodJpaEntity, CargoRatePeriodJpaEntity.Key> {

    List<CargoRatePeriodJpaEntity> findByRouteIdIn(Collection<UUID> routeIds);
}
