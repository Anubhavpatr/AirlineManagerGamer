package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Spring Data repositories of {@code workforce}, {@code hiring_request} and (round 12) {@code training_request}. */
final class WorkforceSpringDataRepositories {

    private WorkforceSpringDataRepositories() {
    }

    interface Workforces extends JpaRepository<WorkforceJpaEntity, UUID> {

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT w FROM WorkforceJpaEntity w WHERE w.playerId = :playerId")
        Optional<WorkforceJpaEntity> findByIdForUpdate(@Param("playerId") UUID playerId);

        /** Hiring timeout claim (index {@code ix_hiring_request_pending}); locks only the workforce rows. */
        @Query(value = "SELECT w.* FROM workforce w JOIN hiring_request h ON h.player_id = w.player_id"
                + " WHERE h.status = 'PAYMENT_PENDING' AND h.requested_at <= :cutoff"
                + " ORDER BY h.requested_at, w.player_id LIMIT :limit FOR UPDATE OF w SKIP LOCKED", nativeQuery = true)
        List<WorkforceJpaEntity> findWithOverdueHiringForUpdateSkipLocked(@Param("cutoff") Instant cutoff,
                                                                          @Param("limit") int limit);

        /**
         * Round 12: the second claim of the {@code staff.hiring-timeout} job, overdue trainings (index
         * {@code ix_training_request_pending}); locks only the workforce rows.
         */
        @Query(value = "SELECT w.* FROM workforce w JOIN training_request t ON t.player_id = w.player_id"
                + " WHERE t.status = 'PAYMENT_PENDING' AND t.requested_at <= :cutoff"
                + " ORDER BY t.requested_at, w.player_id LIMIT :limit FOR UPDATE OF w SKIP LOCKED", nativeQuery = true)
        List<WorkforceJpaEntity> findWithOverdueTrainingForUpdateSkipLocked(@Param("cutoff") Instant cutoff,
                                                                            @Param("limit") int limit);

        @Query("SELECT w.dailyPayroll FROM WorkforceJpaEntity w WHERE w.playerId = :playerId")
        Optional<Long> findDailyPayroll(@Param("playerId") UUID playerId);
    }

    interface Hirings extends JpaRepository<HiringRequestJpaEntity, UUID> {

        List<HiringRequestJpaEntity> findByPlayerIdOrderByRequestedAtAscRequestIdAsc(UUID playerId);

        Optional<HiringRequestJpaEntity> findByRequestIdAndPlayerId(UUID requestId, UUID playerId);

        /** A scalar read: no managed entity, so a later read under the workforce lock sees the current row. */
        @Query("SELECT h.playerId FROM HiringRequestJpaEntity h WHERE h.requestId = :requestId")
        Optional<UUID> findPlayerIdByRequestId(@Param("requestId") UUID requestId);
    }

    interface Trainings extends JpaRepository<TrainingRequestJpaEntity, UUID> {

        List<TrainingRequestJpaEntity> findByPlayerIdOrderByRequestedAtAscRequestIdAsc(UUID playerId);

        Optional<TrainingRequestJpaEntity> findByRequestIdAndPlayerId(UUID requestId, UUID playerId);

        /** A scalar read: no managed entity, so a later read under the workforce lock sees the current row. */
        @Query("SELECT t.playerId FROM TrainingRequestJpaEntity t WHERE t.requestId = :requestId")
        Optional<UUID> findPlayerIdByRequestId(@Param("requestId") UUID requestId);
    }
}
