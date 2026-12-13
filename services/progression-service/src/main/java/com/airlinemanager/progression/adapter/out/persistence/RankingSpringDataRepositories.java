package com.airlinemanager.progression.adapter.out.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Spring Data repositories of the ranking tables. */
final class RankingSpringDataRepositories {

    private RankingSpringDataRepositories() {
    }

    interface Cursors extends JpaRepository<RankingCursorJpaEntity, Short> {

        /** The ranking job's claim: held by another replica = empty (ADR 0019). */
        @Query(value = "SELECT * FROM ranking_cursor WHERE id = 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
        Optional<RankingCursorJpaEntity> claimSkipLocked();
    }

    interface Snapshots extends JpaRepository<RankingSnapshotJpaEntity, LocalDate> {

        Optional<RankingSnapshotJpaEntity> findFirstByOrderByGameDayDesc();
    }

    interface Entries extends JpaRepository<RankingEntryJpaEntity, RankingEntryJpaEntity.Key> {

        List<RankingEntryJpaEntity> findByGameDay(LocalDate gameDay);

        List<RankingEntryJpaEntity> findByGameDayOrderByPosition(LocalDate gameDay, Pageable page);

        List<RankingEntryJpaEntity> findByGameDayAndTierOrderByPosition(LocalDate gameDay, String tier, Pageable page);

        int countByGameDay(LocalDate gameDay);

        int countByGameDayAndTier(LocalDate gameDay, String tier);

        /** The rank-publish claim (index {@code ix_ranking_entry_unpublished}). */
        @Query(value = "SELECT * FROM ranking_entry WHERE NOT published ORDER BY game_day, position LIMIT :limit"
                + " FOR UPDATE SKIP LOCKED", nativeQuery = true)
        List<RankingEntryJpaEntity> claimUnpublishedSkipLocked(@Param("limit") int limit);
    }
}
