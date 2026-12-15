package com.airlinemanager.cargo.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface CargoServiceSettingSpringDataRepository
        extends JpaRepository<CargoServiceSettingJpaEntity, CargoServiceSettingJpaEntity.Key> {

    List<CargoServiceSettingJpaEntity> findByPlayerId(UUID playerId);
}
