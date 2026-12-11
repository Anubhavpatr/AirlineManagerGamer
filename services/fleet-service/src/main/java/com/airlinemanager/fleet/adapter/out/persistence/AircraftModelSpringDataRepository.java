package com.airlinemanager.fleet.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface AircraftModelSpringDataRepository extends JpaRepository<AircraftModelJpaEntity, String> {

    List<AircraftModelJpaEntity> findAllByOrderByPriceAscModelIdAsc();
}
