package com.airlinemanager.operations.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.out.AirportCatalogue;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.application.port.out.StudyDiscountRepository;
import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import com.airlinemanager.operations.domain.model.StudyDiscounts;
import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketStatus;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyStatus;

import java.time.Clock;
import java.time.Duration;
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

/** In-memory adapters for application tests: no Spring, no database. Locks are no-ops. */
final class InMemoryFakes {

    private InMemoryFakes() {
    }

    static final class Events implements DomainEventPublisher {
        final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        <T extends DomainEvent> List<T> of(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }

        void clear() {
            published.clear();
        }
    }

    /** {@code player_study_discount} in memory; {@code lockOrCreate} inserts the zero row like the database. */
    static final class Discounts implements StudyDiscountRepository {
        final Map<PlayerId, StudyDiscounts> rows = new HashMap<>();

        @Override
        public Optional<StudyDiscounts> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public StudyDiscounts lockOrCreate(PlayerId playerId) {
            return rows.computeIfAbsent(playerId, StudyDiscounts::none);
        }

        @Override
        public void save(StudyDiscounts discounts) {
            rows.put(discounts.playerId(), discounts);
        }
    }

    static final class Inbox implements ProcessedEvents {
        final Set<UUID> seen = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return seen.add(eventId);
        }
    }

    static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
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

    static final class Clocks implements GameClockRepository {
        GameClock clock;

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

    static final class Markets implements RouteMarketRepository {
        final Map<RouteId, RouteMarket> byId = new LinkedHashMap<>();

        @Override
        public void lockForReplication(RouteId routeId) {
        }

        @Override
        public Optional<RouteMarket> findById(RouteId routeId) {
            return Optional.ofNullable(byId.get(routeId));
        }

        @Override
        public Optional<RouteMarket> findByIdForUpdate(RouteId routeId) {
            return findById(routeId);
        }

        @Override
        public Map<RouteId, RouteMarket> findByIds(Collection<RouteId> routeIds) {
            Map<RouteId, RouteMarket> found = new HashMap<>();
            routeIds.forEach(id -> findById(id).ifPresent(m -> found.put(id, m)));
            return found;
        }

        @Override
        public List<RouteMarket> findOpenByPlayer(PlayerId playerId) {
            return byId.values().stream().filter(m -> m.isOwnedBy(playerId) && m.status() == MarketStatus.OPEN).toList();
        }

        @Override
        public void save(RouteMarket market) {
            byId.put(market.routeId(), market);
        }
    }

    static final class Replica implements FlownAircraftReplica {
        final Map<UUID, FlownSegment> segments = new LinkedHashMap<>();

        @Override
        public void lockAircraft(AircraftId aircraftId) {
        }

        @Override
        public Optional<FlownSegment> findOpenForUpdate(AircraftId aircraftId) {
            return segments.values().stream().filter(s -> s.aircraftId().equals(aircraftId) && s.isOpen()).findFirst();
        }

        @Override
        public void save(FlownSegment segment) {
            segments.put(segment.segmentId(), segment);
        }

        @Override
        public List<FlownSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame) {
            return segments.values().stream().filter(s -> s.playerId().equals(playerId)
                    && s.fromGame().isBefore(toGame) && (s.toGame() == null || s.toGame().isAfter(fromGame))).toList();
        }

        @Override
        public List<FlownSegment> findOpenByRoute(RouteId routeId) {
            return segments.values().stream().filter(s -> s.routeId().equals(routeId) && s.isOpen()).toList();
        }

        List<FlownSegment> of(AircraftId aircraftId) {
            return segments.values().stream().filter(s -> s.aircraftId().equals(aircraftId)).toList();
        }
    }

    static final class Cursors implements SettlementCursors {
        final Map<PlayerId, SettlementCursor> byPlayer = new TreeMap<>(Comparator.comparing(PlayerId::value));
        final Set<PlayerId> lockedElsewhere = new HashSet<>();

        @Override
        public void lockForCreation(PlayerId playerId) {
        }

        @Override
        public Optional<SettlementCursor> find(PlayerId playerId) {
            return Optional.ofNullable(byPlayer.get(playerId));
        }

        @Override
        public void insert(SettlementCursor cursor) {
            if (byPlayer.putIfAbsent(cursor.playerId(), cursor) != null) {
                throw new IllegalStateException("duplicate key settlement_cursor " + cursor.playerId());
            }
        }

        @Override
        public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
            return byPlayer.values().stream()
                    .filter(c -> after == null || c.playerId().value().compareTo(after.value()) > 0)
                    .filter(c -> c.lastSettledGameDay().isBefore(lastCompleteDay))
                    .filter(c -> !lockedElsewhere.contains(c.playerId()))
                    .limit(limit).map(SettlementCursor::playerId).toList();
        }

        @Override
        public Optional<SettlementCursor> findForUpdateSkipLocked(PlayerId playerId) {
            return lockedElsewhere.contains(playerId) ? Optional.empty() : find(playerId);
        }

        @Override
        public Optional<SettlementCursor> findForUpdate(PlayerId playerId) {
            return find(playerId);
        }

        @Override
        public void save(SettlementCursor cursor) {
            byPlayer.put(cursor.playerId(), cursor);
        }
    }

    static final class Results implements DailyResultRepository {
        final Map<RequestId, DailyResult> byRequest = new LinkedHashMap<>();

        @Override
        public void insert(DailyResult result) {
            boolean taken = byRequest.values().stream().anyMatch(r -> r.playerId().equals(result.playerId())
                    && r.gameDay().equals(result.gameDay()));
            if (taken || byRequest.containsKey(result.requestId())) {
                throw new IllegalStateException("duplicate key ux_daily_result_player_day");
            }
            byRequest.put(result.requestId(), result);
        }

        @Override
        public Optional<DailyResult> findByRequestIdForUpdate(RequestId requestId) {
            return Optional.ofNullable(byRequest.get(requestId));
        }

        @Override
        public void save(DailyResult result) {
            byRequest.put(result.requestId(), result);
        }

        @Override
        public List<DailyResult> findLatest(PlayerId playerId, int days) {
            return byRequest.values().stream().filter(r -> r.playerId().equals(playerId))
                    .sorted(Comparator.comparing(DailyResult::gameDay).reversed()).limit(days).toList();
        }

        Optional<DailyResult> on(PlayerId playerId, LocalDate day) {
            return byRequest.values().stream().filter(r -> r.playerId().equals(playerId) && r.gameDay().equals(day))
                    .findFirst();
        }
    }

    static final class Studies implements MarketStudyRepository {
        final Map<StudyId, MarketStudy> byId = new LinkedHashMap<>();

        @Override
        public Optional<MarketStudy> findById(StudyId id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<MarketStudy> findByDebitRequestIdForUpdate(RequestId requestId) {
            return byId.values().stream().filter(s -> s.debitRequestId().equals(requestId)).findFirst();
        }

        @Override
        public List<MarketStudy> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return byId.values().stream().filter(s -> s.status() == StudyStatus.PENDING_PAYMENT
                    && !s.requestedAt().isAfter(cutoff)).limit(limit).toList();
        }

        @Override
        public void save(MarketStudy study) {
            byId.put(study.id(), study);
        }
    }

    static final class Airports implements AirportCatalogue {
        final Map<Iata, AirportSnapshot> byIata = new HashMap<>();
        int calls;

        @Override
        public Optional<AirportSnapshot> findByIata(Iata iata) {
            calls++;
            return Optional.ofNullable(byIata.get(iata));
        }
    }

    /** {@code loan_charge}. */
    static final class LoanCharges implements LoanChargeReplica {
        final Map<UUID, LoanCharge> rows = new LinkedHashMap<>();

        @Override
        public boolean insertIfAbsent(LoanCharge charge) {
            return rows.putIfAbsent(charge.loanId(), charge) == null;
        }

        @Override
        public Optional<LoanCharge> findForUpdate(UUID loanId) {
            return Optional.ofNullable(rows.get(loanId));
        }

        @Override
        public void save(LoanCharge charge) {
            rows.put(charge.loanId(), charge);
        }

        @Override
        public List<LoanCharge> findByPlayer(PlayerId playerId) {
            return rows.values().stream().filter(r -> r.playerId().equals(playerId)).toList();
        }
    }

    /** {@code payroll_rate} (round 10, B1). */
    static final class PayrollRates implements PayrollRateReplica {
        final Map<PlayerId, PayrollRate> rows = new LinkedHashMap<>();

        @Override
        public boolean insertIfAbsent(PayrollRate rate) {
            return rows.putIfAbsent(rate.playerId(), rate) == null;
        }

        @Override
        public Optional<PayrollRate> findForUpdate(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId));
        }

        @Override
        public void save(PayrollRate rate) {
            rows.put(rate.playerId(), rate);
        }

        @Override
        public Optional<PayrollRate> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId));
        }
    }

    /** {@code spending_level_history}; records the locks taken. */
    static final class Spending implements SpendingLevels {
        final List<SpendingChange> rows = new ArrayList<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public Optional<SpendingChange> findNewestForUpdate(PlayerId playerId) {
            locks.add("row:" + playerId);
            return findNewest(playerId);
        }

        @Override
        public void lockFirstChange(PlayerId playerId) {
            locks.add("advisory:" + playerId);
        }

        @Override
        public void insert(SpendingChange change) {
            if (rows.stream().anyMatch(r -> r.playerId().equals(change.playerId())
                    && r.effectiveFrom().equals(change.effectiveFrom()))) {
                throw new IllegalStateException("duplicate key");
            }
            rows.add(change);
        }

        @Override
        public Optional<SpendingChange> findNewest(PlayerId playerId) {
            return rows.stream().filter(r -> r.playerId().equals(playerId))
                    .max(Comparator.comparing(SpendingChange::effectiveFrom));
        }

        @Override
        public SpendingLevel levelOn(PlayerId playerId, LocalDate day) {
            return rows.stream().filter(r -> r.playerId().equals(playerId) && !r.effectiveFrom().isAfter(day))
                    .max(Comparator.comparing(SpendingChange::effectiveFrom)).map(SpendingChange::level)
                    .orElse(SpendingLevel.NEUTRAL);
        }
    }

    /** {@code characteristic_allocation}: the larger total wins. */
    static final class Allocations implements CharacteristicAllocations {
        final Map<PlayerId, Map<Characteristic, Integer>> totals = new HashMap<>();

        @Override
        public boolean raise(PlayerId playerId, Characteristic characteristic, int total, Instant allocatedAt) {
            Map<Characteristic, Integer> mine = totals.computeIfAbsent(playerId, p -> new java.util.EnumMap<>(Characteristic.class));
            Integer current = mine.get(characteristic);
            if (current != null && current >= total) {
                return false;
            }
            mine.put(characteristic, total);
            return true;
        }

        @Override
        public Map<Characteristic, Integer> totals(PlayerId playerId) {
            return Map.copyOf(totals.getOrDefault(playerId, Map.of()));
        }
    }

    /** {@code training_points_history} (round 12); records the locks taken. */
    static final class TrainingPointsFake implements com.airlinemanager.operations.application.port.out.TrainingPointsHistory {
        final List<com.airlinemanager.operations.domain.model.TrainingPointsChange> rows = new ArrayList<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public boolean insertIfAbsent(com.airlinemanager.operations.domain.model.TrainingPointsChange change) {
            if (find(change.playerId(), change.effectiveFrom()).isPresent()) {
                return false;
            }
            rows.add(change);
            return true;
        }

        @Override
        public Optional<com.airlinemanager.operations.domain.model.TrainingPointsChange> findForUpdate(
                PlayerId playerId, LocalDate effectiveFrom) {
            locks.add("row:" + playerId + ":" + effectiveFrom);
            return find(playerId, effectiveFrom);
        }

        @Override
        public void save(com.airlinemanager.operations.domain.model.TrainingPointsChange change) {
            rows.removeIf(r -> r.playerId().equals(change.playerId()) && r.effectiveFrom().equals(change.effectiveFrom()));
            rows.add(change);
        }

        @Override
        public Map<Characteristic, Integer> pointsOn(PlayerId playerId, LocalDate day) {
            return rows.stream().filter(r -> r.playerId().equals(playerId) && !r.effectiveFrom().isAfter(day))
                    .max(Comparator.comparing(com.airlinemanager.operations.domain.model.TrainingPointsChange::effectiveFrom))
                    .map(com.airlinemanager.operations.domain.model.TrainingPointsChange::points)
                    .orElseGet(com.airlinemanager.operations.domain.model.TrainingPointsChange::none);
        }

        private Optional<com.airlinemanager.operations.domain.model.TrainingPointsChange> find(PlayerId playerId,
                                                                                            LocalDate day) {
            return rows.stream().filter(r -> r.playerId().equals(playerId) && r.effectiveFrom().equals(day))
                    .findFirst();
        }
    }

    /** {@code cargo_demand_penalty_history} (round 13); records the locks taken. */
    static final class DemandPenaltyFake implements com.airlinemanager.operations.application.port.out.DemandPenaltyHistory {
        final List<com.airlinemanager.operations.domain.model.DemandPenaltyChange> rows = new ArrayList<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public boolean insertIfAbsent(com.airlinemanager.operations.domain.model.DemandPenaltyChange change) {
            if (find(change.playerId(), change.effectiveFrom()).isPresent()) {
                return false;
            }
            rows.add(change);
            return true;
        }

        @Override
        public Optional<com.airlinemanager.operations.domain.model.DemandPenaltyChange> findForUpdate(
                PlayerId playerId, LocalDate effectiveFrom) {
            locks.add("row:" + playerId + ":" + effectiveFrom);
            return find(playerId, effectiveFrom);
        }

        @Override
        public void save(com.airlinemanager.operations.domain.model.DemandPenaltyChange change) {
            rows.removeIf(r -> r.playerId().equals(change.playerId()) && r.effectiveFrom().equals(change.effectiveFrom()));
            rows.add(change);
        }

        @Override
        public int penaltyBpOn(PlayerId playerId, LocalDate day) {
            return rows.stream().filter(r -> r.playerId().equals(playerId) && !r.effectiveFrom().isAfter(day))
                    .max(Comparator.comparing(com.airlinemanager.operations.domain.model.DemandPenaltyChange::effectiveFrom))
                    .map(com.airlinemanager.operations.domain.model.DemandPenaltyChange::penaltyBp).orElse(0);
        }

        private Optional<com.airlinemanager.operations.domain.model.DemandPenaltyChange> find(PlayerId playerId,
                                                                                            LocalDate day) {
            return rows.stream().filter(r -> r.playerId().equals(playerId) && r.effectiveFrom().equals(day))
                    .findFirst();
        }
    }

    /** {@code service_setting_history}; records the locks taken. */
    static final class ServiceSettingsFake implements com.airlinemanager.operations.application.port.out.ServiceSettingsRepository {
        final List<com.airlinemanager.operations.domain.model.ServiceSettingChange> rows = new ArrayList<>();
        final List<String> locks = new ArrayList<>();

        @Override
        public Optional<com.airlinemanager.operations.domain.model.ServiceSettingChange> findNewestForUpdate(
                PlayerId playerId, com.airlinemanager.operations.domain.model.ServiceId serviceId) {
            locks.add("row:" + playerId + ":" + serviceId);
            return Optional.ofNullable(findNewest(playerId).get(serviceId));
        }

        @Override
        public void lockFirstChange(PlayerId playerId, com.airlinemanager.operations.domain.model.ServiceId serviceId) {
            locks.add("advisory:" + playerId + ":" + serviceId);
        }

        @Override
        public void insert(com.airlinemanager.operations.domain.model.ServiceSettingChange change) {
            if (rows.stream().anyMatch(r -> r.playerId().equals(change.playerId()) && r.serviceId() == change.serviceId()
                    && r.effectiveFrom().equals(change.effectiveFrom()))) {
                throw new IllegalStateException("duplicate key");
            }
            rows.add(change);
        }

        @Override
        public Map<com.airlinemanager.operations.domain.model.ServiceId,
                com.airlinemanager.operations.domain.model.ServiceSettingChange> findNewest(PlayerId playerId) {
            Map<com.airlinemanager.operations.domain.model.ServiceId,
                    com.airlinemanager.operations.domain.model.ServiceSettingChange> newest = new HashMap<>();
            for (var r : rows) {
                if (r.playerId().equals(playerId)) {
                    newest.merge(r.serviceId(), r, (a, b) -> a.effectiveFrom().isAfter(b.effectiveFrom()) ? a : b);
                }
            }
            return newest;
        }

        @Override
        public com.airlinemanager.operations.domain.model.ServiceSettings settingsOn(PlayerId playerId, LocalDate day) {
            Map<com.airlinemanager.operations.domain.model.ServiceId, LocalDate> from = new HashMap<>();
            Map<com.airlinemanager.operations.domain.model.ServiceId, Integer> settings = new HashMap<>();
            for (var r : rows) {
                if (r.playerId().equals(playerId) && !r.effectiveFrom().isAfter(day)
                        && (from.get(r.serviceId()) == null || r.effectiveFrom().isAfter(from.get(r.serviceId())))) {
                    from.put(r.serviceId(), r.effectiveFrom());
                    settings.put(r.serviceId(), r.setting());
                }
            }
            return new com.airlinemanager.operations.domain.model.ServiceSettings(settings);
        }
    }

    /** {@code service_unlock}: insert if absent, never updated. */
    static final class ServiceUnlocksFake implements com.airlinemanager.operations.application.port.out.ServiceUnlocks {
        final List<com.airlinemanager.operations.domain.model.ServiceUnlock> rows = new ArrayList<>();

        @Override
        public boolean insertIfAbsent(com.airlinemanager.operations.domain.model.ServiceUnlock unlock) {
            if (rows.stream().anyMatch(r -> r.playerId().equals(unlock.playerId()) && r.serviceId() == unlock.serviceId()
                    && r.side() == unlock.side())) {
                return false;
            }
            return rows.add(unlock);
        }

        @Override
        public java.util.Set<com.airlinemanager.operations.domain.model.ServiceSide> sidesOf(PlayerId playerId,
                com.airlinemanager.operations.domain.model.ServiceId serviceId) {
            return all(playerId).getOrDefault(serviceId, java.util.Set.of());
        }

        @Override
        public Map<com.airlinemanager.operations.domain.model.ServiceId,
                java.util.Set<com.airlinemanager.operations.domain.model.ServiceSide>> all(PlayerId playerId) {
            Map<com.airlinemanager.operations.domain.model.ServiceId,
                    java.util.Set<com.airlinemanager.operations.domain.model.ServiceSide>> all = new HashMap<>();
            for (var r : rows) {
                if (r.playerId().equals(playerId)) {
                    all.computeIfAbsent(r.serviceId(), k -> new java.util.HashSet<>()).add(r.side());
                }
            }
            return all;
        }
    }
}
