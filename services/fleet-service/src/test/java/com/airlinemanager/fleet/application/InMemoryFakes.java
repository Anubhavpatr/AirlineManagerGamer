package com.airlinemanager.fleet.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.DiscountCaps;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.application.port.out.RunwayCategories;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.MoneyRequest;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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

/** In-memory implementations of the output ports, for application tests without Spring. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    /** Stores restored copies, like the real adapter, so a test never shares an instance with the service. */
    public static class InMemoryAircraftRepository implements AircraftRepository {
        private final Map<AircraftId, Aircraft> aircraft = new LinkedHashMap<>();
        public final List<String> locks;

        public InMemoryAircraftRepository() {
            this(new ArrayList<>());
        }

        /** With a lock log shared with other fakes, to check a lock order across repositories. */
        public InMemoryAircraftRepository(List<String> locks) {
            this.locks = locks;
        }

        @Override
        public void lockRegistrations(PlayerId playerId) {
            locks.add("registrations:" + playerId);
        }

        @Override
        public boolean registrationExists(PlayerId playerId, Registration registration) {
            return aircraft.values().stream().anyMatch(a -> a.isOwnedBy(playerId)
                    && a.registration().equals(registration));
        }

        @Override
        public Optional<Aircraft> findById(AircraftId id) {
            return Optional.ofNullable(aircraft.get(id)).map(InMemoryAircraftRepository::copy);
        }

        @Override
        public Optional<Aircraft> findByIdForUpdate(AircraftId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        /** Ids in here count as held by another transaction: SKIP LOCKED leaves them out. */
        public final java.util.Set<AircraftId> heldElsewhere = new java.util.HashSet<>();

        @Override
        public Optional<Aircraft> findByIdForUpdateSkipLocked(AircraftId id) {
            locks.add("skip-locked:" + id);
            return heldElsewhere.contains(id) ? Optional.empty() : findById(id);
        }

        @Override
        public List<Aircraft> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return aircraft.values().stream()
                    .filter(a -> !heldElsewhere.contains(a.id()))
                    .filter(a -> a.pendingRequest().filter(r -> !r.requestedAt().isAfter(cutoff)).isPresent())
                    .sorted(Comparator.comparing(a -> a.pendingRequest().orElseThrow().requestedAt()))
                    .limit(limit).peek(a -> locks.add("skip-locked:" + a.id()))
                    .map(InMemoryAircraftRepository::copy).toList();
        }

        @Override
        public List<Aircraft> findDeliveryDueForUpdateSkipLocked(Instant now, int limit) {
            return aircraft.values().stream()
                    .filter(a -> !heldElsewhere.contains(a.id()))
                    .filter(a -> a.status() == AircraftStatus.IN_DELIVERY
                            && !a.deliveryDueAt().orElseThrow().isAfter(now))
                    .sorted(Comparator.comparing(a -> a.deliveryDueAt().orElseThrow()))
                    .limit(limit).peek(a -> locks.add("skip-locked:" + a.id()))
                    .map(InMemoryAircraftRepository::copy).toList();
        }

        @Override
        public Optional<Aircraft> findByRequestIdForUpdate(RequestId requestId) {
            locks.add("request:" + requestId);
            return aircraft.values().stream().filter(a -> a.hasRequest(requestId)).findFirst()
                    .map(InMemoryAircraftRepository::copy);
        }

        @Override
        public List<Aircraft> findByPlayer(PlayerId playerId) {
            return aircraft.values().stream().filter(a -> a.isOwnedBy(playerId))
                    .sorted(Comparator.comparing(Aircraft::orderedAt).reversed())
                    .map(InMemoryAircraftRepository::copy).toList();
        }

        @Override
        public List<AircraftId> findWithPendingRequestAtOrBefore(Instant cutoff, int limit) {
            return aircraft.values().stream()
                    .filter(a -> a.pendingRequest().filter(r -> !r.requestedAt().isAfter(cutoff)).isPresent())
                    .limit(limit).map(Aircraft::id).toList();
        }

        @Override
        public List<AircraftId> findAssignedTo(RouteId routeId) {
            return aircraft.values().stream()
                    .filter(a -> a.assignment().filter(x -> x.routeId().equals(routeId)).isPresent())
                    .map(Aircraft::id).toList();
        }

        @Override
        public List<AircraftId> findAssigned(AircraftId after, int limit) {
            return aircraft.values().stream().filter(a -> a.assignment().isPresent()).map(Aircraft::id)
                    .sorted(Comparator.comparing(AircraftId::value))
                    .filter(id -> after == null || id.value().compareTo(after.value()) > 0)
                    .limit(limit).toList();
        }

        @Override
        public Aircraft save(Aircraft a) {
            aircraft.put(a.id(), copy(a));
            return a;
        }

        /** Like the primary key: an existing id fails. */
        @Override
        public Aircraft insert(Aircraft a) {
            if (aircraft.containsKey(a.id())) {
                throw new IllegalStateException("duplicate key aircraft_pkey: " + a.id());
            }
            locks.add("insert:" + a.id());
            aircraft.put(a.id(), copy(a));
            return a;
        }

        public List<Aircraft> all() {
            return aircraft.values().stream().map(InMemoryAircraftRepository::copy).toList();
        }

        public Aircraft get(AircraftId id) {
            return copy(aircraft.get(id));
        }

        public int size() {
            return aircraft.size();
        }

        public static Aircraft copy(Aircraft a) {
            return Aircraft.restore(a.id(), a.playerId(), a.model(), a.registration(), a.price(), a.cabin(),
                    a.status(), a.assignment().orElse(null), a.wear(), List.<MoneyRequest>copyOf(a.requests()),
                    a.cancelReason().orElse(null), a.orderedAt(), a.deliveredAt().orElse(null),
                    a.deliveryDueAt().orElse(null), a.soldAt().orElse(null));
        }
    }

    public static class InMemoryModelCatalogue implements AircraftModelCatalogue {
        private final Map<AircraftModelId, AircraftModel> models = new LinkedHashMap<>();

        public InMemoryModelCatalogue(AircraftModel... all) {
            for (AircraftModel m : all) {
                models.put(m.id(), m);
            }
        }

        @Override
        public List<AircraftModel> findAll() {
            return models.values().stream().sorted(Comparator.comparing(m -> m.price().amount())).toList();
        }

        @Override
        public Optional<AircraftModel> findById(AircraftModelId id) {
            return Optional.ofNullable(models.get(id));
        }
    }

    public static class InMemoryRouteReplica implements RouteReplica {
        public final Map<RouteId, OwnedRoute> routes = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public Optional<OwnedRoute> findById(RouteId id) {
            return Optional.ofNullable(routes.get(id));
        }

        @Override
        public void lockForReplication(RouteId id) {
            locks.add("replication:" + id);
        }

        @Override
        public Optional<OwnedRoute> findByIdForShare(RouteId id) {
            locks.add("share:" + id);
            return findById(id);
        }

        @Override
        public Optional<OwnedRoute> findByIdForUpdate(RouteId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        @Override
        public void save(OwnedRoute route) {
            routes.put(route.id(), route);
        }
    }

    public static class FakeRunwayCategories implements RunwayCategories {
        public final Map<Iata, RunwayCategory> categories = new LinkedHashMap<>();
        public final List<Iata> lookups = new ArrayList<>();
        public boolean unavailable;

        public FakeRunwayCategories with(String iata, int category) {
            categories.put(new Iata(iata), new RunwayCategory(category));
            return this;
        }

        @Override
        public Optional<RunwayCategory> categoryOf(Iata iata) {
            lookups.add(iata);
            if (unavailable) {
                throw new AirportsUnavailableException("world-service is down");
            }
            return Optional.ofNullable(categories.get(iata));
        }
    }

    public static class InMemoryGameClockRepository implements GameClockRepository {
        public GameClock clock;
        public int locks;

        public InMemoryGameClockRepository(GameClock clock) {
            this.clock = clock;
        }

        @Override
        public Optional<GameClock> find() {
            return Optional.ofNullable(clock);
        }

        @Override
        public void lockForProjection() {
            locks++;
        }

        @Override
        public void save(GameClock clock) {
            this.clock = clock;
        }
    }

    /** {@code player_unlocked_model} in memory: the PK {@code (player, model)} decides, as in the database. */
    public static class InMemoryModelUnlocks implements ModelUnlocks {
        public final Map<PlayerId, Set<AircraftModelId>> unlocked = new LinkedHashMap<>();

        @Override
        public Set<AircraftModelId> unlockedBy(PlayerId playerId) {
            return Set.copyOf(unlocked.getOrDefault(playerId, Set.of()));
        }

        @Override
        public boolean unlock(PlayerId playerId, AircraftModelId modelId, String researchId, Instant unlockedAt) {
            return unlocked.computeIfAbsent(playerId, p -> new HashSet<>()).add(modelId);
        }
    }

    /** {@code aircraft_order} in memory; stores restored copies like the real adapter. */
    public static class InMemoryAircraftOrderRepository implements AircraftOrderRepository {
        public final Map<AircraftOrderId, AircraftOrder> orders = new LinkedHashMap<>();
        public final List<String> locks;

        public InMemoryAircraftOrderRepository() {
            this(new ArrayList<>());
        }

        /** With a lock log shared with other fakes, to check a lock order across repositories. */
        public InMemoryAircraftOrderRepository(List<String> locks) {
            this.locks = locks;
        }
        /** Ids in here count as held by another transaction: SKIP LOCKED leaves them out. */
        public final Set<AircraftOrderId> heldElsewhere = new HashSet<>();

        @Override
        public Optional<AircraftOrder> findById(AircraftOrderId id) {
            return Optional.ofNullable(orders.get(id)).map(InMemoryAircraftOrderRepository::copy);
        }

        @Override
        public Optional<AircraftOrder> findByIdForUpdateSkipLocked(AircraftOrderId id) {
            locks.add("skip-locked:" + id);
            return heldElsewhere.contains(id) ? Optional.empty() : findById(id);
        }

        @Override
        public Optional<AircraftOrder> findByRequestIdForUpdate(RequestId requestId) {
            locks.add("request:" + requestId);
            return orders.values().stream().filter(o -> o.requestId().equals(requestId)).findFirst()
                    .map(InMemoryAircraftOrderRepository::copy);
        }

        @Override
        public List<AircraftOrderId> claimPaidSkipLocked(AircraftOrderId after, int limit) {
            return orders.values().stream()
                    .filter(o -> o.status() == OrderStatus.PAID && !heldElsewhere.contains(o.id()))
                    .map(AircraftOrder::id)
                    .sorted(Comparator.comparing(AircraftOrderId::value))
                    .filter(id -> after == null || id.value().compareTo(after.value()) > 0)
                    .limit(limit).peek(id -> locks.add("claim:" + id)).toList();
        }

        @Override
        public List<AircraftOrder> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return orders.values().stream()
                    .filter(o -> !heldElsewhere.contains(o.id()))
                    .filter(o -> o.status() == OrderStatus.PAYMENT_PENDING && !o.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(AircraftOrder::requestedAt))
                    .limit(limit).peek(o -> locks.add("skip-locked:" + o.id()))
                    .map(InMemoryAircraftOrderRepository::copy).toList();
        }

        @Override
        public AircraftOrder save(AircraftOrder order) {
            orders.put(order.id(), copy(order));
            return order;
        }

        public AircraftOrder get(AircraftOrderId id) {
            return copy(orders.get(id));
        }

        public static AircraftOrder copy(AircraftOrder o) {
            return AircraftOrder.restore(o.id(), o.playerId(), o.modelId(), o.cabin(), o.quantity(), o.unitPrice(),
                    o.discountBp(), o.total(), o.requestId(), o.status(), o.created(), o.requestedAt(),
                    o.resolvedAt().orElse(null), o.refundRequestId().orElse(null));
        }
    }

    /** {@code purchase_discount_cap} in memory: insert-if-absent with the base cap, then "lock" and save. */
    public static class InMemoryDiscountCaps implements DiscountCaps {
        public final Map<PlayerId, PurchaseDiscountCap> caps = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public PurchaseDiscountCap find(PlayerId playerId) {
            return caps.getOrDefault(playerId, PurchaseDiscountCap.base(playerId));
        }

        @Override
        public PurchaseDiscountCap lockOrCreate(PlayerId playerId) {
            locks.add("cap:" + playerId);
            return caps.computeIfAbsent(playerId, PurchaseDiscountCap::base);
        }

        @Override
        public void save(PurchaseDiscountCap cap) {
            if (!caps.containsKey(cap.playerId())) {
                throw new IllegalStateException("Save after lockOrCreate only");
            }
            caps.put(cap.playerId(), cap);
        }
    }

    public static class InMemoryProcessedEvents implements ProcessedEvents {
        public final Set<UUID> processed = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return processed.add(eventId);
        }
    }

    public static class RecordingEventPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        public <T extends DomainEvent> List<T> ofType(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }

        public List<String> types() {
            return published.stream().map(e -> e.getClass().getSimpleName()).toList();
        }
    }

    /** A clock the test moves by hand. */
    public static class MutableClock extends Clock {
        private Instant now;

        public MutableClock(Instant start) {
            this.now = start;
        }

        public void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
