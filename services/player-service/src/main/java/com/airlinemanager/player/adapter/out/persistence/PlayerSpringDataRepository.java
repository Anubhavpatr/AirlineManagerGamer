package com.airlinemanager.player.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface PlayerSpringDataRepository extends JpaRepository<PlayerJpaEntity, UUID> {

    /** {@code SELECT … FOR UPDATE}: the row stays locked until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PlayerJpaEntity p WHERE p.id = :id")
    Optional<PlayerJpaEntity> findByIdForUpdate(@Param("id") UUID id);
}
