package com.airlinemanager.staff.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface GameClockSpringDataRepository extends JpaRepository<GameClockJpaEntity, Short> {
}
