package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface HomeOperationsSpringDataRepository extends JpaRepository<HomeOperationsJpaEntity, UUID> {
}
