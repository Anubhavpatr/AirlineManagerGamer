package com.airlinemanager.progression.adapter.out.persistence;

import com.airlinemanager.progression.application.port.out.RankingStore;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.Tier;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
class RankingPersistenceAdapter implements RankingStore {

    private final RankingSpringDataRepositories.Cursors cursors;
    private final RankingSpringDataRepositories.Snapshots snapshots;
    private final RankingSpringDataRepositories.Entries entries;

    RankingPersistenceAdapter(RankingSpringDataRepositories.Cursors cursors,
                              RankingSpringDataRepositories.Snapshots snapshots,
                              RankingSpringDataRepositories.Entries entries) {
        this.cursors = cursors;
        this.snapshots = snapshots;
        this.entries = entries;
    }

    @Override
    public Optional<CursorClaim> claimCursor() {
        return cursors.claimSkipLocked().map(c -> new CursorClaim(Optional.ofNullable(c.getLastBuilt())));
    }

    @Override
    public void advanceCursor(LocalDate builtDay, Instant now) {
        RankingCursorJpaEntity cursor = cursors.findById(RankingCursorJpaEntity.ID)
                .orElseThrow(() -> new IllegalStateException("ranking_cursor row 1 is missing (V1 inserts it)"));
        cursor.advance(builtDay, now);
        cursors.saveAndFlush(cursor);
    }

    @Override
    public boolean snapshotExists(LocalDate gameDay) {
        return snapshots.existsById(gameDay);
    }

    @Override
    public void saveSnapshot(LocalDate gameDay, List<RankingEntry> lines, Instant now) {
        snapshots.saveAndFlush(new RankingSnapshotJpaEntity(gameDay, lines.size(), now));
        entries.saveAll(lines.stream().map(e -> new RankingEntryJpaEntity(e.gameDay(), e.playerId().value(),
                e.position(), e.previousPosition(), e.sevenDayAverage(), e.stars(), e.tier().name())).toList());
        entries.flush();
    }

    @Override
    public Map<PlayerId, Integer> positions(LocalDate gameDay) {
        return entries.findByGameDay(gameDay).stream()
                .collect(Collectors.toMap(e -> new PlayerId(e.getPlayerId()), RankingEntryJpaEntity::getPosition));
    }

    @Override
    public List<Publishable> claimUnpublished(int limit) {
        List<RankingEntryJpaEntity> claimed = entries.claimUnpublishedSkipLocked(limit);
        Map<LocalDate, Integer> players = snapshots.findAllById(claimed.stream()
                        .map(RankingEntryJpaEntity::getGameDay).distinct().toList()).stream()
                .collect(Collectors.toMap(RankingSnapshotJpaEntity::getGameDay, RankingSnapshotJpaEntity::getPlayers));
        return claimed.stream().map(e -> new Publishable(toDomain(e), players.get(e.getGameDay()))).toList();
    }

    @Override
    public void markPublished(List<RankingEntry> published) {
        List<RankingEntryJpaEntity> rows = entries.findAllById(published.stream()
                .map(e -> new RankingEntryJpaEntity.Key(e.gameDay(), e.playerId().value())).toList());
        rows.forEach(RankingEntryJpaEntity::markPublished);
        entries.saveAllAndFlush(rows);
    }

    @Override
    public Optional<LocalDate> latestSnapshotDay() {
        return snapshots.findFirstByOrderByGameDayDesc().map(RankingSnapshotJpaEntity::getGameDay);
    }

    @Override
    public List<RankingEntry> page(LocalDate gameDay, Optional<Tier> tier, int offset, int limit) {
        Pageable page = new OffsetPageable(offset, limit);
        List<RankingEntryJpaEntity> rows = tier.isEmpty() ? entries.findByGameDayOrderByPosition(gameDay, page)
                : entries.findByGameDayAndTierOrderByPosition(gameDay, tier.get().name(), page);
        return rows.stream().map(RankingPersistenceAdapter::toDomain).toList();
    }

    @Override
    public int count(LocalDate gameDay, Optional<Tier> tier) {
        return tier.isEmpty() ? entries.countByGameDay(gameDay)
                : entries.countByGameDayAndTier(gameDay, tier.get().name());
    }

    @Override
    public Optional<RankingEntry> entryOf(LocalDate gameDay, PlayerId playerId) {
        return entries.findById(new RankingEntryJpaEntity.Key(gameDay, playerId.value()))
                .map(RankingPersistenceAdapter::toDomain);
    }

    private static RankingEntry toDomain(RankingEntryJpaEntity e) {
        return new RankingEntry(e.getGameDay(), new PlayerId(e.getPlayerId()), e.getPosition(),
                e.getPreviousPosition(), e.getSevenDayAverage(), e.getStars(), Tier.valueOf(e.getTier()));
    }
}
