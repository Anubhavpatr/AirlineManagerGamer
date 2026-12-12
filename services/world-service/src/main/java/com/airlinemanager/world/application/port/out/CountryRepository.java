package com.airlinemanager.world.application.port.out;

import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;

import java.util.List;
import java.util.Optional;

/** Read-only access to the country reference data. */
public interface CountryRepository {

    /** Every country, ordered by name. */
    List<Country> findAll();

    Optional<Country> findByCode(CountryCode code);
}
