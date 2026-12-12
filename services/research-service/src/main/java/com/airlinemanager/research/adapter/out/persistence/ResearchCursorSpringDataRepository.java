package com.airlinemanager.research.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ResearchCursorSpringDataRepository extends JpaRepository<ResearchCursorJpaEntity, UUID> {

    /**
     * Claim of job {@code research.budget}: players after {@code after} never credited or credited before
     * {@code today}, by id, {@code FOR UPDATE SKIP LOCKED} (ADR 0019). Native: JPQL has no {@code SKIP LOCKED}.
     */
    @Query(value = "SELECT * FROM research_cursor WHERE (last_credited_game_day IS NULL"
            + " OR last_credited_game_day < :today) AND player_id > :after"
            + " ORDER BY player_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<ResearchCursorJpaEntity> claimDueSkipLocked(@Param("after") UUID after, @Param("today") LocalDate today,
                                                     @Param("limit") int limit);

    @Query(value = "SELECT * FROM research_cursor WHERE player_id = :playerId FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<ResearchCursorJpaEntity> findForUpdateSkipLocked(@Param("playerId") UUID playerId);
}
