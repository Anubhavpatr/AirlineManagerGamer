package com.airlinemanager.progression.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface StandingDaySpringDataRepository extends JpaRepository<StandingDayJpaEntity, StandingDayJpaEntity.Key> {

    List<StandingDayJpaEntity> findByPlayerIdOrderByGameDay(UUID playerId);

    List<StandingDayJpaEntity> findByPlayerIdIn(Collection<UUID> playerIds);
}
