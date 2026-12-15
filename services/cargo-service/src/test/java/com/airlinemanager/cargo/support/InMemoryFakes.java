package com.airlinemanager.cargo.support;

import com.airlinemanager.cargo.application.port.out.CargoCursorRepository;
import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.GameClock;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.domaincore.DomainEvent;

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
import java.util.UUID;

/** In-memory ports for the cargo tests (no Spring, no database). Aggregates are copied in and out, as rows are. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    public static final class MutableClock extends Clock {
        public Instant now;

        public MutableClock(Instant now) {
            this.now = now;
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    public static final class Inbox implements ProcessedEvents {
        final Set<UUID> seen = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return seen.add(eventId);
        }
    }

    public static final class Events implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        public <T> List<T> of(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    public static final class Clocks implements GameClockRepository {
        public GameClock clock;

        @Override public Optional<GameClock> find() { return Optional.ofNullable(clock); }
        @Override public void lockForProjection() { }
        @Override public void save(GameClock c) { clock = c; }
    }

    public static final class Markets implements CargoMarketRepository {
        final Map<RouteId, CargoMarket> rows = new LinkedHashMap<>();

        private static CargoMarket copy(CargoMarket m) {
            return CargoMarket.restore(m.routeId(), m.playerId(), m.from(), m.to(), m.terms(),
                    m.rateChangedAt().orElse(null), m.status(), m.history());
        }

        @Override
        public boolean insertIfAbsent(CargoMarket market) {
            return rows.putIfAbsent(market.routeId(), copy(market)) == null;
        }

        @Override
        public Optional<CargoMarket> findByIdForUpdate(RouteId routeId) {
            return Optional.ofNullable(rows.get(routeId)).map(Markets::copy);
        }

        @Override
        public void save(CargoMarket market) {
            rows.put(market.routeId(), copy(market));
        }

        @Override
        public List<CargoMarket> findOpenByPlayer(PlayerId playerId) {
            return rows.values().stream().filter(m -> m.isOpen() && m.isOwnedBy(playerId))
                    .sorted(Comparator.comparing((CargoMarket m) -> m.from().code()).thenComparing(m -> m.to().code()))
                    .map(Markets::copy).toList();
        }

        @Override
        public List<CargoMarket> findByIds(Collection<RouteId> routeIds) {
            return rows.values().stream().filter(m -> routeIds.contains(m.routeId())).map(Markets::copy).toList();
        }
    }

    public static final class Segments implements FreighterSegments {
        public final Map<UUID, FreighterSegment> rows = new LinkedHashMap<>();

        @Override
        public void lockAircraft(AircraftId aircraftId) {
        }

        @Override
        public Optional<FreighterSegment> findOpenForUpdate(AircraftId aircraftId) {
            return rows.values().stream().filter(s -> s.isOpen() && s.aircraftId().equals(aircraftId)).findFirst();
        }

        @Override
        public void save(FreighterSegment segment) {
            rows.put(segment.segmentId(), segment);
        }

        @Override
        public List<FreighterSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame) {
            return rows.values().stream().filter(s -> s.playerId().equals(playerId) && s.fromGame().isBefore(toGame)
                    && (s.toGame() == null || s.toGame().isAfter(fromGame))).toList();
        }

        @Override
        public List<FreighterSegment> findOpenByPlayer(PlayerId playerId) {
            return rows.values().stream().filter(s -> s.isOpen() && s.playerId().equals(playerId)).toList();
        }

        @Override
        public List<FreighterSegment> findOpenByRoute(RouteId routeId) {
            return rows.values().stream().filter(s -> s.isOpen() && s.routeId().equals(routeId)).toList();
        }
    }

    public static final class Unlocks implements CargoUnlockRepository {
        final Map<PlayerId, Set<String>> rows = new HashMap<>();

        @Override
        public boolean insertIfAbsent(CargoUnlock unlock) {
            return rows.computeIfAbsent(unlock.playerId(), p -> new HashSet<>()).add(unlock.ref());
        }

        @Override
        public CargoUnlocks findByPlayer(PlayerId playerId) {
            return new CargoUnlocks(rows.getOrDefault(playerId, Set.of()));
        }
    }

    public static final class Services implements CargoServicesRepository {
        final Map<PlayerId, CargoServices> rows = new HashMap<>();

        @Override
        public Optional<CargoServices> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId)).map(s -> CargoServices.restore(playerId, s.history()));
        }

        @Override
        public CargoServices findOrCreateForUpdate(PlayerId playerId) {
            rows.putIfAbsent(playerId, CargoServices.neutral(playerId));
            return find(playerId).orElseThrow();
        }

        @Override
        public void save(CargoServices services) {
            rows.put(services.playerId(), CargoServices.restore(services.playerId(), services.history()));
        }
    }

    public static final class Cursors implements CargoCursorRepository {
        public final Map<PlayerId, CargoCursor> rows = new LinkedHashMap<>();
        /** Players whose row another transaction holds (SKIP LOCKED skips them). */
        public final Set<PlayerId> heldElsewhere = new HashSet<>();

        @Override
        public boolean insertIfAbsent(CargoCursor cursor) {
            return rows.putIfAbsent(cursor.playerId(), cursor) == null;
        }

        @Override
        public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
            return rows.values().stream().filter(c -> !c.nextGameDay().isAfter(lastCompleteDay))
                    .map(CargoCursor::playerId).filter(p -> !heldElsewhere.contains(p))
                    .sorted(Comparator.comparing(PlayerId::toString))
                    .filter(p -> after == null || p.toString().compareTo(after.toString()) > 0).limit(limit).toList();
        }

        @Override
        public Optional<CargoCursor> findForUpdateSkipLocked(PlayerId playerId) {
            return heldElsewhere.contains(playerId) ? Optional.empty() : Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public void save(CargoCursor cursor) {
            rows.put(cursor.playerId(), cursor);
        }
    }

    public static final class Days implements CargoDayRepository {
        public final Map<UUID, CargoDay> rows = new LinkedHashMap<>();

        private static CargoDay copy(CargoDay d) {
            return CargoDay.restore(d.playerId(), d.gameDay(), d.tonnes(), d.revenue(), d.flightCosts(),
                    d.serviceCost(), d.requestId(), d.status());
        }

        @Override
        public void insert(CargoDay day) {
            if (rows.putIfAbsent(day.requestId(), copy(day)) != null) {
                throw new IllegalStateException("duplicate key " + day.playerId() + " " + day.gameDay());
            }
        }

        @Override
        public Optional<CargoDay> findByRequestIdForUpdate(UUID requestId) {
            return Optional.ofNullable(rows.get(requestId)).map(Days::copy);
        }

        @Override
        public void save(CargoDay day) {
            rows.put(day.requestId(), copy(day));
        }

        @Override
        public List<CargoDay> findLatest(PlayerId playerId, int limit) {
            return rows.values().stream().filter(d -> d.playerId().equals(playerId))
                    .sorted(Comparator.comparing(CargoDay::gameDay).reversed()).limit(limit).map(Days::copy).toList();
        }
    }
}
