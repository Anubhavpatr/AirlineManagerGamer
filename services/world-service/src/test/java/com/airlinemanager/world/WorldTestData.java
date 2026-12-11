package com.airlinemanager.world;

import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;

/** Reference data for tests, shaped like the seeded rows. */
public final class WorldTestData {

    public static final Country AE = country("AE", "United Arab Emirates", Continent.AS);
    public static final Country GB = country("GB", "United Kingdom", Continent.EU);
    public static final Country FR = country("FR", "France", Continent.EU);
    public static final Country BL = country("BL", "Saint Barthélemy", Continent.NA);

    private WorldTestData() {
    }

    public static Country country(String code, String name, Continent continent) {
        return new Country(new CountryCode(code), name, continent);
    }

    public static Airport airport(String iata, String name, String city, Country country, long passengers) {
        return Airport.of(new Iata(iata), name, city, country, new Coordinates(0, 0), 3500,
                new AnnualPassengers(passengers));
    }

    public static Airport dxb() {
        return Airport.of(new Iata("DXB"), "Dubai International Airport", "Dubai", AE,
                new Coordinates(25.2528, 55.3644), 4447, new AnnualPassengers(92_000_000));
    }
}
