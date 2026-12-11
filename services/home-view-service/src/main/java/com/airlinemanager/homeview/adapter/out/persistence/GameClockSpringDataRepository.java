package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface GameClockSpringDataRepository extends JpaRepository<GameClockJpaEntity, Short> {
}
