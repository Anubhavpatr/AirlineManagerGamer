package com.airlinemanager.world.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;
import com.airlinemanager.world.domain.model.Iata;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** In-memory implementations of the output ports, for application tests without Spring. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    public static class InMemoryGameWorldRepository implements GameWorldRepository {
        public final Map<GameWorldId, GameWorld> worlds = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public Optional<GameWorld> findById(GameWorldId id) {
            return Optional.ofNullable(worlds.get(id));
        }

        @Override
        public void lockForStart(GameWorldId id) {
            locks.add("start:" + id);
        }

        @Override
        public GameWorld save(GameWorld world) {
            worlds.put(world.id(), world);
            return world;
        }
    }

    public static class InMemoryAirportRepository implements AirportRepository {
        public final Map<Iata, Airport> airports = new LinkedHashMap<>();
        public final List<String> searches = new ArrayList<>();

        public InMemoryAirportRepository with(Airport... seed) {
            for (Airport a : seed) {
                airports.put(a.iata(), a);
            }
            return this;
        }

        @Override
        public Optional<Airport> findByIata(Iata iata) {
            return Optional.ofNullable(airports.get(iata));
        }

        @Override
        public List<Airport> findAll() {
            return airports.values().stream().sorted(Comparator.comparing(a -> a.iata().code())).toList();
        }

        @Override
        public List<Airport> search(String text) {
            searches.add(text);
            String t = text.toLowerCase(Locale.ROOT);
            return findAll().stream()
                    .filter(a -> a.name().toLowerCase(Locale.ROOT).contains(t)
                            || a.city().toLowerCase(Locale.ROOT).contains(t)
                            || a.iata().code().toLowerCase(Locale.ROOT).contains(t))
                    .toList();
        }

        @Override
        public List<Airport> findByCountry(CountryCode country) {
            return airports.values().stream()
                    .filter(a -> a.countryCode().equals(country))
                    .sorted(Comparator.comparing((Airport a) -> a.annualPassengers().value()).reversed()
                            .thenComparing(a -> a.iata().code()))
                    .toList();
        }

        @Override
        public Map<CountryCode, Integer> countByCountry() {
            Map<CountryCode, Integer> counts = new LinkedHashMap<>();
            airports.values().forEach(a -> counts.merge(a.countryCode(), 1, Integer::sum));
            return counts;
        }
    }

    public static class InMemoryCountryRepository implements CountryRepository {
        public final Map<CountryCode, Country> countries = new LinkedHashMap<>();

        public InMemoryCountryRepository with(Country... seed) {
            for (Country c : seed) {
                countries.put(c.code(), c);
            }
            return this;
        }

        @Override
        public List<Country> findAll() {
            return countries.values().stream().sorted(Comparator.comparing(Country::name)).toList();
        }

        @Override
        public Optional<Country> findByCode(CountryCode code) {
            return Optional.ofNullable(countries.get(code));
        }
    }

    public static class RecordingDomainEventPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }
    }
}
