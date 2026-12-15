package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface CargoDaySpringDataRepository extends JpaRepository<CargoDayJpaEntity, CargoDayJpaEntity.Key> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM CargoDayJpaEntity d WHERE d.requestId = :requestId")
    Optional<CargoDayJpaEntity> findByRequestIdForUpdate(@Param("requestId") UUID requestId);

    @Query("SELECT d FROM CargoDayJpaEntity d WHERE d.playerId = :playerId ORDER BY d.gameDay DESC")
    List<CargoDayJpaEntity> findLatest(@Param("playerId") UUID playerId, Pageable page);
}
