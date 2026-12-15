package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface CargoServicesSpringDataRepository extends JpaRepository<CargoServicesJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM CargoServicesJpaEntity s WHERE s.playerId = :playerId")
    Optional<CargoServicesJpaEntity> findForUpdate(@Param("playerId") UUID playerId);
}
