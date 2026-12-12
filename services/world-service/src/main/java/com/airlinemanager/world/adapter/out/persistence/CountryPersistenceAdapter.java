package com.airlinemanager.world.adapter.out.persistence;

import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
class CountryPersistenceAdapter implements CountryRepository {

    private final CountrySpringDataRepository repository;

    CountryPersistenceAdapter(CountrySpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<Country> findAll() {
        return repository.findAllByOrderByNameAsc().stream().map(CountryPersistenceAdapter::toDomain).toList();
    }

    @Override
    public Optional<Country> findByCode(CountryCode code) {
        return repository.findById(code.code()).map(CountryPersistenceAdapter::toDomain);
    }

    static Country toDomain(CountryJpaEntity e) {
        return new Country(new CountryCode(e.getCode()), e.getName(), Continent.valueOf(e.getContinent()));
    }
}
