package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface PlayerResearchSpringDataRepository extends JpaRepository<PlayerResearchJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PlayerResearchJpaEntity p WHERE p.playerId = :playerId")
    Optional<PlayerResearchJpaEntity> findForUpdate(@Param("playerId") UUID playerId);

    /** The root row, or nothing if another transaction holds it. Native: JPQL has no {@code SKIP LOCKED}. */
    @Query(value = "SELECT * FROM player_research WHERE player_id = :playerId FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<PlayerResearchJpaEntity> findForUpdateSkipLocked(@Param("playerId") UUID playerId);

    @Query("SELECT p.playerId FROM PlayerResearchJpaEntity p JOIN p.payments pay WHERE pay.requestId = :requestId")
    List<UUID> findPlayerByPaymentRequest(@Param("requestId") UUID requestId);

    /**
     * Claim of job {@code research.completion}: players after {@code after} with a due running research,
     * by id, {@code FOR UPDATE OF p SKIP LOCKED} (ADR 0019). Native for {@code SKIP LOCKED}.
     */
    @Query(value = "SELECT p.* FROM player_research p WHERE p.player_id > :after AND EXISTS (SELECT 1 FROM"
            + " research_progress r WHERE r.player_id = p.player_id AND r.status = 'IN_PROGRESS'"
            + " AND r.completes_at <= :now) ORDER BY p.player_id LIMIT :limit FOR UPDATE OF p SKIP LOCKED",
            nativeQuery = true)
    List<PlayerResearchJpaEntity> claimCompletionDueSkipLocked(@Param("after") UUID after, @Param("now") Instant now,
                                                               @Param("limit") int limit);

    /** Claim of job {@code research.payment-timeout} for researches, as above. */
    @Query(value = "SELECT p.* FROM player_research p WHERE p.player_id > :after AND EXISTS (SELECT 1 FROM"
            + " research_progress r WHERE r.player_id = p.player_id AND r.status = 'PAYMENT_PENDING'"
            + " AND r.requested_at <= :cutoff) ORDER BY p.player_id LIMIT :limit FOR UPDATE OF p SKIP LOCKED",
            nativeQuery = true)
    List<PlayerResearchJpaEntity> claimPaymentOverdueSkipLocked(@Param("after") UUID after,
                                                                @Param("cutoff") Instant cutoff,
                                                                @Param("limit") int limit);
}
