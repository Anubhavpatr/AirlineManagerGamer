package com.airlinemanager.world.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/** Add a {@code @Lock(PESSIMISTIC_WRITE) findByIdForUpdate} with the first use case that changes the world. */
interface GameWorldSpringDataRepository extends JpaRepository<GameWorldJpaEntity, String> {
}
