package com.airlinemanager.research.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ProcessedEvents;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.application.port.out.ResearchCursors;
import com.airlinemanager.research.domain.Fixtures;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.GameClock;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabStatus;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchCursor;
import com.airlinemanager.research.domain.model.ResearchTree;

import java.time.Clock;
import java.time.Duration;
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

/** In-memory ports for application tests: no Spring, no database. Row locks are simulated with {@code locked}. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    /** A clock the test moves. */
    public static final class MutableClock extends Clock {
        private Instant now;

        public MutableClock(Instant now) {
            this.now = now;
        }

        public void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    public static final class RecordingPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        public <T extends DomainEvent> List<T> of(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }

        public void clear() {
            published.clear();
        }
    }

    public static final class FixedCatalogue implements ResearchCatalogue {
        private final ResearchTree tree = Fixtures.briefTree();

        @Override
        public ResearchTree tree() {
            return tree;
        }
    }

    public static final class InMemoryProcessedEvents implements ProcessedEvents {
        private final Set<UUID> seen = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return seen.add(eventId);
        }
    }

    public static final class InMemoryGameClocks implements GameClockRepository {
        private GameClock clock;

        @Override
        public Optional<GameClock> find() {
            return Optional.ofNullable(clock);
        }

        @Override
        public void lockForProjection() {
        }

        @Override
        public void save(GameClock clock) {
            this.clock = clock;
        }
    }

    static final Comparator<PlayerId> BY_ID = Comparator.comparing(PlayerId::value);

    public static final class InMemoryPlayerResearch implements PlayerResearchRepository {
        public final Map<PlayerId, PlayerResearch> rows = new LinkedHashMap<>();
        public final Set<PlayerId> locked = new HashSet<>();
        public int saves;

        @Override
        public void lockForCreation(PlayerId playerId) {
        }

        @Override
        public Optional<PlayerResearch> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public Optional<PlayerResearch> findForUpdate(PlayerId playerId) {
            return find(playerId);
        }

        @Override
        public Optional<PlayerResearch> findForUpdateSkipLocked(PlayerId playerId) {
            return locked.contains(playerId) ? Optional.empty() : find(playerId);
        }

        @Override
        public void insert(PlayerResearch research) {
            if (rows.putIfAbsent(research.playerId(), research) != null) {
                throw new IllegalStateException("duplicate key " + research.playerId());
            }
        }

        @Override
        public void save(PlayerResearch research) {
            rows.put(research.playerId(), research);
            saves++;
        }

        @Override
        public Optional<PlayerId> findPlayerByPaymentRequest(RequestId requestId) {
            return rows.values().stream()
                    .filter(r -> r.payments().stream().anyMatch(p -> p.requestId().equals(requestId)))
                    .map(PlayerResearch::playerId).findFirst();
        }

        @Override
        public List<PlayerId> claimCompletionDueSkipLocked(PlayerId after, Instant now, int limit) {
            return rows.values().stream().filter(r -> r.hasCompletionDue(now)).map(PlayerResearch::playerId)
                    .filter(p -> !locked.contains(p) && (after == null || BY_ID.compare(p, after) > 0))
                    .sorted(BY_ID).limit(limit).toList();
        }

        @Override
        public List<PlayerId> claimPaymentOverdueSkipLocked(PlayerId after, Instant cutoff, int limit) {
            return rows.values().stream()
                    .filter(r -> r.payments().stream().anyMatch(p -> p.status().name().equals("PENDING")
                            && !p.requestedAt().isAfter(cutoff)))
                    .map(PlayerResearch::playerId)
                    .filter(p -> !locked.contains(p) && (after == null || BY_ID.compare(p, after) > 0))
                    .sorted(BY_ID).limit(limit).toList();
        }
    }

    public static final class InMemoryCursors implements ResearchCursors {
        public final Map<PlayerId, ResearchCursor> rows = new LinkedHashMap<>();
        public final Set<PlayerId> locked = new HashSet<>();

        @Override
        public boolean exists(PlayerId playerId) {
            return rows.containsKey(playerId);
        }

        @Override
        public void insert(ResearchCursor cursor) {
            if (rows.putIfAbsent(cursor.playerId(), cursor) != null) {
                throw new IllegalStateException("duplicate key " + cursor.playerId());
            }
        }

        @Override
        public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate today, int limit) {
            return rows.values().stream()
                    .filter(c -> c.lastCreditedGameDay() == null || c.lastCreditedGameDay().isBefore(today))
                    .map(ResearchCursor::playerId)
                    .filter(p -> !locked.contains(p) && (after == null || BY_ID.compare(p, after) > 0))
                    .sorted(BY_ID).limit(limit).toList();
        }

        @Override
        public Optional<ResearchCursor> findForUpdateSkipLocked(PlayerId playerId) {
            return locked.contains(playerId) ? Optional.empty() : Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public void save(ResearchCursor cursor) {
            rows.put(cursor.playerId(), cursor);
        }
    }

    public static final class InMemoryConversions implements LabConversionRepository {
        public final Map<ConversionId, LabConversion> rows = new LinkedHashMap<>();

        @Override
        public void lockForCreation(PlayerId playerId) {
        }

        @Override
        public boolean hasLiveConversionOn(PlayerId playerId, LocalDate gameDay) {
            return rows.values().stream().anyMatch(c -> c.playerId().equals(playerId) && c.gameDay().equals(gameDay)
                    && c.countsTowardDailyLimit());
        }

        @Override
        public Optional<LabConversion> findById(ConversionId id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public Optional<LabConversion> findByRequestIdForUpdate(RequestId requestId) {
            return rows.values().stream()
                    .filter(c -> c.debitRequestId().equals(requestId) || c.creditRequestId().equals(requestId))
                    .findFirst();
        }

        @Override
        public List<ConversionId> claimOverdueSkipLocked(ConversionId after, Instant cutoff, int limit) {
            return rows.values().stream()
                    .filter(c -> c.status() == LabStatus.PAYMENT_PENDING && !c.requestedAt().isAfter(cutoff))
                    .map(LabConversion::id)
                    .filter(id -> after == null || id.value().compareTo(after.value()) > 0)
                    .sorted(Comparator.comparing(ConversionId::value)).limit(limit).toList();
        }

        @Override
        public Optional<LabConversion> findForUpdateSkipLocked(ConversionId id) {
            return findById(id);
        }

        @Override
        public void save(LabConversion conversion) {
            rows.put(conversion.id(), conversion);
        }
    }
}
