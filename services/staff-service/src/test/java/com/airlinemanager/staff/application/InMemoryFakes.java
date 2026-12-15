package com.airlinemanager.staff.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.out.GameClockRepository;
import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.application.port.out.ProcessedEvents;
import com.airlinemanager.staff.application.port.out.StaffedAssets;
import com.airlinemanager.staff.application.port.out.WorkforcePayroll;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.GameClock;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffedAsset;
import com.airlinemanager.staff.domain.model.Workforce;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory ports for the staff application tests (no Spring, no database). */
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

        void clear() {
            published.clear();
        }
    }

    static final class Clocks implements GameClockRepository {
        GameClock clock;

        @Override public Optional<GameClock> find() { return Optional.ofNullable(clock); }
        @Override public void lockForProjection() { }
        @Override public void save(GameClock c) { clock = c; }
    }

    /** {@code research_perk} (round 13); records the locks taken. */
    static final class Perks implements com.airlinemanager.staff.application.port.out.ResearchPerkRepository {
        final Map<PlayerId, com.airlinemanager.staff.domain.model.ResearchPerkRecord> rows = new LinkedHashMap<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public boolean insertIfAbsent(com.airlinemanager.staff.domain.model.ResearchPerkRecord row) {
            return rows.putIfAbsent(row.playerId(), row) == null;
        }

        @Override
        public Optional<com.airlinemanager.staff.domain.model.ResearchPerkRecord> findForUpdate(PlayerId playerId) {
            locks.add("perk:" + playerId);
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public void save(com.airlinemanager.staff.domain.model.ResearchPerkRecord row) {
            rows.put(row.playerId(), row);
        }

        @Override
        public com.airlinemanager.staff.domain.model.ResearchPerks perksOf(PlayerId playerId) {
            return rows.containsKey(playerId) ? rows.get(playerId).perks()
                    : com.airlinemanager.staff.domain.model.ResearchPerks.NONE;
        }
    }

    /** {@code workforce} and {@code hiring_request}; records the locks taken. */
    static final class Workforces implements WorkforceRepository, WorkforcePayroll {
        final Map<PlayerId, Workforce> rows = new LinkedHashMap<>();
        final List<String> locks = new ArrayList<>();
        /** Players whose row another transaction holds (SKIP LOCKED skips them). */
        final Set<PlayerId> heldElsewhere = new HashSet<>();

        @Override
        public Optional<Workforce> findByIdForUpdate(PlayerId playerId) {
            locks.add("row:" + playerId);
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public void lockFirstInsert(PlayerId playerId) {
            locks.add("advisory:" + playerId);
        }

        @Override
        public void insert(Workforce workforce) {
            if (rows.putIfAbsent(workforce.playerId(), workforce) != null) {
                throw new IllegalStateException("duplicate key " + workforce.playerId());
            }
        }

        @Override
        public void save(Workforce workforce) {
            if (!rows.containsKey(workforce.playerId())) {
                throw new IllegalStateException("no row " + workforce.playerId());
            }
            rows.put(workforce.playerId(), workforce);
        }

        @Override
        public Optional<Workforce> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public Optional<HiringRequest> findHiring(PlayerId playerId, UUID requestId) {
            return find(playerId).flatMap(w -> w.hiring(requestId));
        }

        @Override
        public Optional<PlayerId> findPlayerByHiringRequestId(UUID requestId) {
            return rows.values().stream().filter(w -> w.hiring(requestId).isPresent()).map(Workforce::playerId)
                    .findFirst();
        }

        @Override
        public Optional<com.airlinemanager.staff.domain.model.TrainingRequest> findTraining(PlayerId playerId,
                                                                                         UUID requestId) {
            return find(playerId).flatMap(w -> w.training(requestId));
        }

        @Override
        public Optional<PlayerId> findPlayerByTrainingRequestId(UUID requestId) {
            return rows.values().stream().filter(w -> w.training(requestId).isPresent()).map(Workforce::playerId)
                    .findFirst();
        }

        @Override
        public List<Workforce> findWithOverdueTrainingForUpdateSkipLocked(Instant cutoff, int limit) {
            locks.add("claim:training");
            return rows.values().stream()
                    .filter(w -> !heldElsewhere.contains(w.playerId()))
                    .filter(w -> w.pendingTraining().filter(t -> !t.requestedAt().isAfter(cutoff)).isPresent())
                    .sorted(Comparator.comparing(w -> w.pendingTraining().orElseThrow().requestedAt()))
                    .limit(limit).toList();
        }

        @Override
        public List<Workforce> findWithOverdueHiringForUpdateSkipLocked(Instant cutoff, int limit) {
            return rows.values().stream()
                    .filter(w -> !heldElsewhere.contains(w.playerId()))
                    .filter(w -> w.pendingHiring().filter(h -> !h.requestedAt().isAfter(cutoff)).isPresent())
                    .sorted(Comparator.comparing(w -> w.pendingHiring().orElseThrow().requestedAt()))
                    .limit(limit).toList();
        }

        @Override
        public long dailyPayroll(PlayerId playerId) {
            return find(playerId).map(Workforce::dailyPayroll).orElse(0L);
        }
    }

    record AssetKey(AssetKind kind, String assetId) {
    }

    static final class Assets implements StaffedAssets {
        final Map<AssetKey, StaffedAsset> rows = new LinkedHashMap<>();

        @Override
        public boolean insertIfAbsent(StaffedAsset asset) {
            return rows.putIfAbsent(new AssetKey(asset.kind(), asset.assetId()), asset) == null;
        }

        @Override
        public Optional<StaffedAsset> findForUpdate(AssetKind kind, String assetId) {
            return Optional.ofNullable(rows.get(new AssetKey(kind, assetId)));
        }

        @Override
        public void markRemoved(AssetKind kind, String assetId, Instant now) {
            StaffedAsset a = rows.get(new AssetKey(kind, assetId));
            rows.put(new AssetKey(kind, assetId),
                    new StaffedAsset(a.playerId(), a.kind(), a.assetId(), a.jobs(), true, now));
        }
    }

    static final class Payroll implements PayrollRepository {
        final Map<PlayerId, PayrollCursor> cursors = new LinkedHashMap<>();
        final Map<String, PayrollDay> days = new LinkedHashMap<>();
        final Set<PlayerId> heldElsewhere = new HashSet<>();

        static String key(PlayerId player, LocalDate day) {
            return player + "/" + day;
        }

        @Override
        public boolean insertIfAbsent(PayrollCursor cursor) {
            return cursors.putIfAbsent(cursor.playerId(), cursor) == null;
        }

        @Override
        public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
            return cursors.values().stream()
                    .filter(c -> !heldElsewhere.contains(c.playerId()))
                    .filter(c -> c.lastPaidGameDay().map(d -> d.isBefore(lastCompleteDay)).orElse(true))
                    .map(PayrollCursor::playerId)
                    .sorted(Comparator.comparing(PlayerId::toString))
                    .filter(p -> after == null || p.toString().compareTo(after.toString()) > 0)
                    .limit(limit).toList();
        }

        @Override
        public Optional<PayrollCursor> findForUpdateSkipLocked(PlayerId playerId) {
            return heldElsewhere.contains(playerId) ? Optional.empty() : Optional.ofNullable(cursors.get(playerId));
        }

        @Override
        public Optional<PayrollCursor> findForUpdate(PlayerId playerId) {
            return Optional.ofNullable(cursors.get(playerId));
        }

        @Override
        public void save(PayrollCursor cursor) {
            cursors.put(cursor.playerId(), cursor);
        }

        @Override
        public void insertDay(PayrollDay day) {
            if (days.putIfAbsent(key(day.playerId(), day.gameDay()), day) != null) {
                throw new IllegalStateException("duplicate key payroll_day " + day.gameDay());
            }
        }

        @Override
        public void saveDay(PayrollDay day) {
            days.put(key(day.playerId(), day.gameDay()), day);
        }

        @Override
        public Optional<PayrollDay> findDayByRequestId(UUID requestId) {
            return days.values().stream().filter(d -> d.requestId().equals(requestId)).findFirst();
        }

        @Override
        public Optional<PlayerId> findPlayerByDayRequestId(UUID requestId) {
            return findDayByRequestId(requestId).map(PayrollDay::playerId);
        }

        @Override
        public Optional<PayrollCursor> find(PlayerId playerId) {
            return Optional.ofNullable(cursors.get(playerId));
        }
    }
}
