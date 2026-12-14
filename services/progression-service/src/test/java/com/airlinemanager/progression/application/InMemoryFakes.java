package com.airlinemanager.progression.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.application.port.out.GameClockRepository;
import com.airlinemanager.progression.application.port.out.PlayerNames;
import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import com.airlinemanager.progression.application.port.out.RankingStore;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.GameClock;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.Standing;
import com.airlinemanager.progression.domain.model.StandingDay;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** In-memory ports for application tests (rows are copied, as a database would). */
final class InMemoryFakes {

    private InMemoryFakes() {
    }

    static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    static final class Inbox implements ProcessedEvents {
        final Set<UUID> seen = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return seen.add(eventId);
        }
    }

    static final class Events implements DomainEventPublisher {
        final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        <T> List<T> of(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    static final class Clocks implements GameClockRepository {
        GameClock clock;

        @Override public Optional<GameClock> find() { return Optional.ofNullable(clock); }
        @Override public void lockForProjection() { }
        @Override public void save(GameClock c) { clock = c; }
    }

    record StoredStanding(Integer stars, LocalDate firstDay, List<StandingDay> days) {
    }

    static final class Standings implements StandingRepository {
        final Map<PlayerId, StoredStanding> rows = new LinkedHashMap<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public Optional<Standing> findByIdForUpdate(PlayerId playerId) {
            locks.add("row:" + playerId);
            return find(playerId);
        }

        @Override
        public void lockFirstInsert(PlayerId playerId) {
            locks.add("advisory:" + playerId);
        }

        @Override
        public void save(Standing s) {
            rows.put(s.playerId(), new StoredStanding(s.stars().orElse(null), s.firstDay().orElse(null), s.days()));
        }

        @Override
        public Optional<Standing> find(PlayerId playerId) {
            StoredStanding r = rows.get(playerId);
            return r == null ? Optional.empty()
                    : Optional.of(Standing.restore(playerId, r.days(), r.stars(), r.firstDay()));
        }

        @Override
        public List<Standing> withDayBetween(LocalDate from, LocalDate to) {
            return rows.keySet().stream()
                    .filter(p -> rows.get(p).days().stream().anyMatch(d -> !d.gameDay().isBefore(from)
                            && !d.gameDay().isAfter(to)))
                    .map(p -> find(p).orElseThrow()).toList();
        }
    }

    static final class Points implements CharacteristicPointsRepository {
        record Row(long unallocated, Map<com.airlinemanager.progression.domain.model.Characteristic, Integer> allocated) {
        }

        final Map<PlayerId, Row> rows = new HashMap<>();
        final Set<String> grants = new HashSet<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public Optional<CharacteristicPoints> findByIdForUpdate(PlayerId playerId) {
            locks.add("row:" + playerId);
            return find(playerId);
        }

        @Override
        public void lockFirstInsert(PlayerId playerId) {
            locks.add("advisory:" + playerId);
        }

        @Override
        public void save(CharacteristicPoints p) {
            rows.put(p.playerId(), new Row(p.unallocated(), p.allocated()));
        }

        @Override
        public Optional<CharacteristicPoints> find(PlayerId playerId) {
            Row r = rows.get(playerId);
            return r == null ? Optional.empty()
                    : Optional.of(CharacteristicPoints.restore(playerId, r.unallocated(), r.allocated()));
        }

        @Override
        public boolean recordGrant(PlayerId playerId, String researchId, long points, Instant at) {
            locks.add("grant:" + researchId);
            return grants.add(playerId + "/" + researchId);
        }
    }

    static final class Names implements PlayerNames {
        record Row(String name, Instant eventAt) {
        }

        final Map<PlayerId, Row> rows = new HashMap<>();

        @Override
        public boolean upsert(PlayerId playerId, String displayName, Instant eventAt) {
            Row r = rows.get(playerId);
            if (r != null && r.eventAt().isAfter(eventAt)) {
                return false;
            }
            rows.put(playerId, new Row(displayName, eventAt));
            return true;
        }

        @Override
        public Map<PlayerId, String> namesOf(Collection<PlayerId> players) {
            Map<PlayerId, String> names = new HashMap<>();
            players.forEach(p -> {
                if (rows.containsKey(p)) {
                    names.put(p, rows.get(p).name());
                }
            });
            return names;
        }
    }

    static final class Ranks implements RankingStore {
        Optional<LocalDate> cursor = Optional.empty();
        boolean cursorHeldElsewhere;
        final TreeMap<LocalDate, List<RankingEntry>> snapshots = new TreeMap<>();
        final Set<String> published = new HashSet<>();
        int snapshotInserts;

        @Override
        public Optional<CursorClaim> claimCursor() {
            return cursorHeldElsewhere ? Optional.empty() : Optional.of(new CursorClaim(cursor));
        }

        @Override
        public void advanceCursor(LocalDate builtDay, Instant now) {
            cursor = Optional.of(builtDay);
        }

        @Override
        public boolean snapshotExists(LocalDate gameDay) {
            return snapshots.containsKey(gameDay);
        }

        @Override
        public void saveSnapshot(LocalDate gameDay, List<RankingEntry> entries, Instant now) {
            if (snapshots.putIfAbsent(gameDay, List.copyOf(entries)) != null) {
                throw new IllegalStateException("duplicate key game_day " + gameDay);
            }
            snapshotInserts++;
        }

        @Override
        public Map<PlayerId, Integer> positions(LocalDate gameDay) {
            Map<PlayerId, Integer> positions = new HashMap<>();
            snapshots.getOrDefault(gameDay, List.of()).forEach(e -> positions.put(e.playerId(), e.position()));
            return positions;
        }

        @Override
        public List<Publishable> claimUnpublished(int limit) {
            return snapshots.entrySet().stream()
                    .flatMap(s -> s.getValue().stream().sorted(Comparator.comparingInt(RankingEntry::position))
                            .filter(e -> !published.contains(key(e)))
                            .map(e -> new Publishable(e, s.getValue().size())))
                    .limit(limit).toList();
        }

        @Override
        public void markPublished(List<RankingEntry> entries) {
            entries.forEach(e -> published.add(key(e)));
        }

        @Override
        public Optional<LocalDate> latestSnapshotDay() {
            return snapshots.isEmpty() ? Optional.empty() : Optional.of(snapshots.lastKey());
        }

        @Override
        public List<RankingEntry> page(LocalDate gameDay, Optional<Tier> tier, int offset, int limit) {
            return filtered(gameDay, tier).stream().skip(offset).limit(limit).toList();
        }

        @Override
        public int count(LocalDate gameDay, Optional<Tier> tier) {
            return filtered(gameDay, tier).size();
        }

        @Override
        public Optional<RankingEntry> entryOf(LocalDate gameDay, PlayerId playerId) {
            return snapshots.getOrDefault(gameDay, List.of()).stream().filter(e -> e.playerId().equals(playerId))
                    .findFirst();
        }

        private List<RankingEntry> filtered(LocalDate gameDay, Optional<Tier> tier) {
            return snapshots.getOrDefault(gameDay, List.of()).stream()
                    .filter(e -> tier.isEmpty() || e.tier() == tier.get())
                    .sorted(Comparator.comparingInt(RankingEntry::position)).toList();
        }

        private static String key(RankingEntry e) {
            return e.gameDay() + "/" + e.playerId();
        }
    }
}
