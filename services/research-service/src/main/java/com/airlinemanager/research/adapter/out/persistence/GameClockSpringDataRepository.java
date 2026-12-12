package com.airlinemanager.research.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface GameClockSpringDataRepository extends JpaRepository<GameClockJpaEntity, Short> {
}
