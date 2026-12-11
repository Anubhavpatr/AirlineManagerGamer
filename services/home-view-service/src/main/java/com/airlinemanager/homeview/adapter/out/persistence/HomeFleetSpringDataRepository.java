package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface HomeFleetSpringDataRepository extends JpaRepository<HomeFleetJpaEntity, UUID> {
}
