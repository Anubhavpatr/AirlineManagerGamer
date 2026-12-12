package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Continent;

import java.util.List;

public interface ListCountriesQuery {

    /** The continent's countries sorted by name, each with its airport count. */
    List<CountrySummary> listCountries(Continent continent);
}
