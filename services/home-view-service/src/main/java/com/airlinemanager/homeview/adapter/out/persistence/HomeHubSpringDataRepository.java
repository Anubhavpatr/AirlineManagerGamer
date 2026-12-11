package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface HomeHubSpringDataRepository extends JpaRepository<HomeHubJpaEntity, UUID> {

    List<HomeHubJpaEntity> findByPlayerIdOrderByEventAtAscIataAscHubIdAsc(UUID playerId);
}
