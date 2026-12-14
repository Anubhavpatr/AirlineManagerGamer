package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface MarketForecastSpringDataRepository extends JpaRepository<MarketForecastJpaEntity, UUID> {

    Optional<MarketForecastJpaEntity> findFirstByPlayerIdAndJudgedAtIsNull(UUID playerId);

    List<MarketForecastJpaEntity> findByPlayerId(UUID playerId);

    List<MarketForecastJpaEntity> findByLoanIdIn(Collection<UUID> loanIds);

    /** The judging claim (ADR 0042): taken after the player's {@code credit_rating} row lock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM MarketForecastJpaEntity f WHERE f.playerId = :playerId AND f.judgedAt IS NULL"
            + " AND f.forecastGameDay <= :gameDay ORDER BY f.loanId")
    List<MarketForecastJpaEntity> findDueUnjudgedForUpdate(@Param("playerId") UUID playerId,
                                                           @Param("gameDay") LocalDate gameDay);

    /** Judged once: the row is written only while {@code judged_at IS NULL}. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE MarketForecastJpaEntity f SET f.actual = :actual, f.scoreChange = :scoreChange,"
            + " f.judgedAt = :judgedAt WHERE f.loanId = :loanId AND f.judgedAt IS NULL")
    int saveJudgement(@Param("loanId") UUID loanId, @Param("actual") Long actual,
                      @Param("scoreChange") int scoreChange, @Param("judgedAt") Instant judgedAt);
}
