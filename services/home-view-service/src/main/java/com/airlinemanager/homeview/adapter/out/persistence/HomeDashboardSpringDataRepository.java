package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface HomeDashboardSpringDataRepository extends JpaRepository<HomeDashboardJpaEntity, UUID> {
}
