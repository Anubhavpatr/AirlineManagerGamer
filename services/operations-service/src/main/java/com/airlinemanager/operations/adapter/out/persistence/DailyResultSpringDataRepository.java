package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DailyResultSpringDataRepository extends JpaRepository<DailyResultJpaEntity, UUID> {

    /** By the day's wallet request id (= the row id), {@code PESSIMISTIC_WRITE}. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM DailyResultJpaEntity r WHERE r.resultId = :requestId")
    Optional<DailyResultJpaEntity> findByRequestIdForUpdate(@Param("requestId") UUID requestId);

    List<DailyResultJpaEntity> findByPlayerIdOrderByGameDayDesc(UUID playerId, Pageable page);
}
