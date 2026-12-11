package com.airlinemanager.wallet.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface WalletSpringDataRepository extends JpaRepository<WalletJpaEntity, UUID> {

    /** {@code SELECT … FOR UPDATE}: the row stays locked until the transaction ends (ADR 0001). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WalletJpaEntity w WHERE w.playerId = :id")
    Optional<WalletJpaEntity> findByIdForUpdate(@Param("id") UUID id);
}
