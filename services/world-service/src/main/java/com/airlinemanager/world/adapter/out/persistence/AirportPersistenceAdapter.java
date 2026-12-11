package com.airlinemanager.world.adapter.out.persistence;

import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
class AirportPersistenceAdapter implements AirportRepository {

    private final AirportSpringDataRepository repository;

    AirportPersistenceAdapter(AirportSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<Airport> findByIata(Iata iata) {
        return repository.findById(iata.code()).map(AirportPersistenceAdapter::toDomain);
    }

    @Override
    public List<Airport> findAll() {
        return repository.findAllByOrderByIataAsc().stream().map(AirportPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Airport> search(String text) {
        return repository.search(containsPattern(text)).stream().map(AirportPersistenceAdapter::toDomain).toList();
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
        return Airport.of(new Iata(e.getIata()), e.getName(), e.getCity(), new CountryCode(e.getCountryCode()),
                new Coordinates(e.getLatitude(), e.getLongitude()), e.getRunwayMeters());
    }
}
