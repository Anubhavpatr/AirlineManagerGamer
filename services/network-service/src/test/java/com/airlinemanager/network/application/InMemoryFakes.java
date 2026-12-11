package com.airlinemanager.network.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;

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
            return Route.restore(r.id(), r.playerId(), r.origin(), r.destination(), r.distanceKm(), r.openingCost(),
                    r.debitRequestId(), r.status(), r.cancelReason().orElse(null), r.refundRequestId().orElse(null),
                    r.requestedAt(), r.openedAt().orElse(null), r.cancelledAt().orElse(null),
                    r.closedAt().orElse(null));
        }
    }

    public static class FakeAirportCatalogue implements AirportCatalogue {
        public final Map<Iata, AirportRef> airports = new LinkedHashMap<>();
        public final List<Iata> lookups = new ArrayList<>();
        public boolean unavailable;

        public FakeAirportCatalogue with(AirportRef... refs) {
            for (AirportRef ref : refs) {
                airports.put(ref.iata(), ref);
            }
            return this;
        }

        @Override
        public Optional<AirportRef> findByIata(Iata iata) {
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
