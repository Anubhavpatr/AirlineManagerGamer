package com.airlinemanager.world.adapter.out.persistence;

import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
class AirportPersistenceAdapter implements AirportRepository {

    private final AirportSpringDataRepository repository;

    AirportPersistenceAdapter(AirportSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<Airport> findByIata(Iata iata) {
        return repository.findWithCountry(iata.code()).map(AirportPersistenceAdapter::toDomain);
    }

    @Override
    public List<Airport> findAll() {
        return repository.findAllWithCountry().stream().map(AirportPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Airport> search(String text) {
        return repository.search(containsPattern(text)).stream().map(AirportPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Airport> findByCountry(CountryCode country) {
        return repository.findByCountryWithCountry(country.code()).stream()
                .map(AirportPersistenceAdapter::toDomain).toList();
    }

    @Override
    public Map<CountryCode, Integer> countByCountry() {
        Map<CountryCode, Integer> counts = new LinkedHashMap<>();
        for (Object[] row : repository.countByCountryCode()) {
            counts.put(new CountryCode((String) row[0]), ((Number) row[1]).intValue());
        }
        return counts;
    }

    /** User text is matched literally: LIKE wildcards in it are escaped. */
    static String containsPattern(String text) {
        String escaped = text.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static Airport toDomain(AirportJpaEntity e) {
        return Airport.of(new Iata(e.getIata()), e.getName(), e.getCity(),
                CountryPersistenceAdapter.toDomain(e.getCountry()),
                new Coordinates(e.getLatitude(), e.getLongitude()), e.getRunwayMeters(),
                new AnnualPassengers(e.getAnnualPassengers()));
    }
}
