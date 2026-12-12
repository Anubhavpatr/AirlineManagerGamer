package com.airlinemanager.network.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.HubRouteStats;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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

    /**
     * Stores restored copies, like the real adapter, so a test never shares an aggregate instance
     * with the service. Enforces the partial unique index on (player, pair).
     */
    public static class InMemoryRouteRepository implements RouteRepository {
        private final Map<RouteId, Route> routes = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public void lockPair(PlayerId playerId, AirportPair pair) {
            locks.add("pair:" + playerId + ":" + pair.key());
        }

        @Override
        public boolean existsPendingOrActive(PlayerId playerId, AirportPair pair) {
            return routes.values().stream().anyMatch(r -> r.isOwnedBy(playerId) && r.pair().equals(pair)
                    && r.status().blocksPair());
        }

        @Override
        public int countOpenedAtHub(HubId hubId) {
            locks.add("count:" + hubId);
            return (int) routes.values().stream()
                    .filter(r -> r.hubId().filter(hubId::equals).isPresent() && r.status().countsTowardsHubDiscount())
                    .count();
        }

        @Override
        public Map<HubId, HubRouteStats> activeRouteStatsByHub(PlayerId playerId) {
            Map<HubId, HubRouteStats> stats = new HashMap<>();
            routes.values().stream()
                    .filter(r -> r.isOwnedBy(playerId) && r.status() == RouteStatus.ACTIVE && r.hubId().isPresent())
                    .forEach(r -> stats.merge(r.hubId().get(), new HubRouteStats(1, r.distanceKm()),
                            (a, b) -> new HubRouteStats(a.routeCount() + b.routeCount(),
                                    a.totalRouteKm() + b.totalRouteKm())));
            return stats;
        }

        @Override
        public Optional<Route> findById(RouteId id) {
            return Optional.ofNullable(routes.get(id)).map(InMemoryRouteRepository::copy);
        }

        @Override
        public Optional<Route> findByIdForUpdate(RouteId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        @Override
        public Optional<Route> findByDebitRequestIdForUpdate(RequestId requestId) {
            locks.add("request:" + requestId);
            return routes.values().stream().filter(r -> r.debitRequestId().equals(requestId)).findFirst()
                    .map(InMemoryRouteRepository::copy);
        }

        @Override
        public List<Route> findByPlayer(PlayerId playerId) {
            return routes.values().stream().filter(r -> r.isOwnedBy(playerId))
                    .sorted(Comparator.comparing(Route::requestedAt).reversed())
                    .map(InMemoryRouteRepository::copy).toList();
        }

        @Override
        public List<Route> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return routes.values().stream()
                    .filter(r -> r.status() == RouteStatus.PENDING_PAYMENT && !r.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(Route::requestedAt))
                    .limit(limit).peek(r -> locks.add("skip-locked:" + r.id()))
                    .map(InMemoryRouteRepository::copy).toList();
        }

        @Override
        public List<RouteId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
            return routes.values().stream()
                    .filter(r -> r.status() == RouteStatus.PENDING_PAYMENT && !r.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(Route::requestedAt))
                    .limit(limit).map(Route::id).toList();
        }

        @Override
        public Route save(Route route) {
            boolean clash = route.status().blocksPair() && routes.values().stream().anyMatch(r ->
                    !r.id().equals(route.id()) && r.isOwnedBy(route.playerId()) && r.pair().equals(route.pair())
                            && r.status().blocksPair());
            if (clash) {
                throw new RouteAlreadyExistsException(route.pair());
            }
            routes.put(route.id(), copy(route));
            return route;
        }

        public Route get(RouteId id) {
            return copy(routes.get(id));
        }

        public int size() {
            return routes.size();
        }

        private static Route copy(Route r) {
            return Route.restore(r.id(), r.playerId(), r.hubId().orElse(null), r.origin(), r.destination(),
                    r.distanceKm(), r.openingCost(), r.grossCost(), r.discountPercent(), r.debitRequestId(), r.status(),
                    r.cancelReason().orElse(null), r.refundRequestId().orElse(null), r.requestedAt(),
                    r.openedAt().orElse(null), r.cancelledAt().orElse(null), r.closedAt().orElse(null),
                    r.marketSizes());
        }
    }

    /**
     * Stores restored copies; enforces the partial unique indexes (one owned hub per player and
     * airport, one free hub per player).
     */
    public static class InMemoryHubRepository implements HubRepository {
        private final Map<HubId, Hub> hubs = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public void lockPlayerHubs(PlayerId playerId) {
            locks.add("player:" + playerId);
        }

        @Override
        public boolean existsOwned(PlayerId playerId, Iata iata) {
            return hubs.values().stream().anyMatch(h -> h.isOwnedBy(playerId) && h.iata().equals(iata)
                    && h.status().isOwned());
        }

        @Override
        public int countOwned(PlayerId playerId) {
            return (int) hubs.values().stream().filter(h -> h.isOwnedBy(playerId) && h.status().isOwned()).count();
        }

        @Override
        public Optional<Hub> findById(HubId id) {
            return Optional.ofNullable(hubs.get(id)).map(InMemoryHubRepository::copy);
        }

        @Override
        public Optional<Hub> findByIdForUpdate(HubId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        @Override
        public Optional<Hub> findActiveByPlayerAndIata(PlayerId playerId, Iata iata) {
            return hubs.values().stream()
                    .filter(h -> h.isOwnedBy(playerId) && h.iata().equals(iata) && h.status() == HubStatus.ACTIVE)
                    .findFirst().map(InMemoryHubRepository::copy);
        }

        @Override
        public Optional<Hub> findByDebitRequestIdForUpdate(RequestId requestId) {
            locks.add("request:" + requestId);
            return hubs.values().stream().filter(h -> h.debitRequestId().filter(requestId::equals).isPresent())
                    .findFirst().map(InMemoryHubRepository::copy);
        }

        @Override
        public List<Hub> findByPlayer(PlayerId playerId) {
            return hubs.values().stream().filter(h -> h.isOwnedBy(playerId))
                    .sorted(Comparator.comparing(Hub::requestedAt))
                    .map(InMemoryHubRepository::copy).toList();
        }

        @Override
        public List<Hub> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return hubs.values().stream()
                    .filter(h -> h.status() == HubStatus.PENDING_PAYMENT && !h.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(Hub::requestedAt))
                    .limit(limit).map(InMemoryHubRepository::copy).toList();
        }

        @Override
        public List<HubId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
            return hubs.values().stream()
                    .filter(h -> h.status() == HubStatus.PENDING_PAYMENT && !h.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(Hub::requestedAt))
                    .limit(limit).map(Hub::id).toList();
        }

        @Override
        public Hub save(Hub hub) {
            boolean clash = hubs.values().stream().anyMatch(h -> !h.id().equals(hub.id())
                    && h.isOwnedBy(hub.playerId())
                    && ((hub.status().isOwned() && h.status().isOwned() && h.iata().equals(hub.iata()))
                    || (hub.free() && h.free())));
            if (clash) {
                throw new HubAlreadyExistsException(hub.iata());
            }
            hubs.put(hub.id(), copy(hub));
            return hub;
        }

        public Hub get(HubId id) {
            return copy(hubs.get(id));
        }

        public int size() {
            return hubs.size();
        }

        private static Hub copy(Hub h) {
            return Hub.restore(h.id(), h.playerId(), h.airport(), h.price(), h.free(), h.debitRequestId().orElse(null),
                    h.status(), h.cancelReason().orElse(null), h.refundRequestId().orElse(null), h.requestedAt(),
                    h.activeAt().orElse(null), h.cancelledAt().orElse(null));
        }
    }

    /** Stores restored copies. */
    public static class InMemoryRouteAuditRepository implements RouteAuditRepository {
        private final Map<AuditId, RouteAudit> audits = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public Optional<RouteAudit> findById(AuditId id) {
            return Optional.ofNullable(audits.get(id)).map(InMemoryRouteAuditRepository::copy);
        }

        @Override
        public Optional<RouteAudit> findByIdForUpdate(AuditId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        @Override
        public Optional<RouteAudit> findByDebitRequestIdForUpdate(RequestId requestId) {
            locks.add("request:" + requestId);
            return audits.values().stream().filter(a -> a.debitRequestId().equals(requestId)).findFirst()
                    .map(InMemoryRouteAuditRepository::copy);
        }

        @Override
        public List<RouteAudit> findByPlayer(PlayerId playerId, Iata from, Iata to) {
            return audits.values().stream()
                    .filter(a -> a.isOwnedBy(playerId))
                    .filter(a -> from == null || a.origin().iata().equals(from))
                    .filter(a -> to == null || a.destination().iata().equals(to))
                    .sorted(Comparator.comparing(RouteAudit::requestedAt).reversed())
                    .map(InMemoryRouteAuditRepository::copy).toList();
        }

        @Override
        public List<RouteAudit> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
            return audits.values().stream()
                    .filter(a -> a.status() == AuditStatus.PENDING_PAYMENT && !a.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(RouteAudit::requestedAt))
                    .limit(limit).map(InMemoryRouteAuditRepository::copy).toList();
        }

        @Override
        public List<AuditId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
            return audits.values().stream()
                    .filter(a -> a.status() == AuditStatus.PENDING_PAYMENT && !a.requestedAt().isAfter(cutoff))
                    .sorted(Comparator.comparing(RouteAudit::requestedAt))
                    .limit(limit).map(RouteAudit::id).toList();
        }

        @Override
        public RouteAudit save(RouteAudit audit) {
            audits.put(audit.id(), copy(audit));
            return audit;
        }

        public RouteAudit get(AuditId id) {
            return copy(audits.get(id));
        }

        public int size() {
            return audits.size();
        }

        private static RouteAudit copy(RouteAudit a) {
            return RouteAudit.restore(a.id(), a.playerId(), a.hubId(), a.origin(), a.destination(), a.distanceKm(),
                    a.cost(), a.debitRequestId(), a.status(), a.cancelReason().orElse(null),
                    a.refundRequestId().orElse(null), a.requestedAt(), a.completedAt().orElse(null),
                    a.cancelledAt().orElse(null), a.result().orElse(null));
        }
    }

    public static class FakeAirportCatalogue implements AirportCatalogue {
        public final Map<Iata, AirportProfile> airports = new LinkedHashMap<>();
        public final List<Iata> lookups = new ArrayList<>();
        public boolean unavailable;

        public FakeAirportCatalogue with(AirportProfile... profiles) {
            for (AirportProfile profile : profiles) {
                airports.put(profile.iata(), profile);
            }
            return this;
        }

        @Override
        public Optional<AirportProfile> findByIata(Iata iata) {
            lookups.add(iata);
            if (unavailable) {
                throw new AirportsUnavailableException("world-service is down");
            }
            return Optional.ofNullable(airports.get(iata));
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
