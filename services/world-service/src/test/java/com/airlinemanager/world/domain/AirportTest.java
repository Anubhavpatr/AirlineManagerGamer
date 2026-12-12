package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AirportTest {

    static Airport dxb(int runwayMeters) {
        return Airport.of(new Iata("DXB"), "Dubai International Airport", "Dubai", WorldTestData.AE,
                new Coordinates(25.2528, 55.3644), runwayMeters, new AnnualPassengers(92_000_000));
    }

    @Test
    void iataIsThreeUpperCaseLetters() {
        assertThat(new Iata("DXB").code()).isEqualTo("DXB");
        assertThat(new Iata("LHR")).isEqualTo(new Iata("LHR"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "DX", "DXBB", "dxb", "D1B", "DX ", "ÄXB"})
    void invalidIataIsRejectedWithACode(String code) {
        assertThatThrownBy(() -> new Iata(code)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_iata");
    }

    @Test
    void parseTrimsAndUpperCasesUserInput() {
        assertThat(Iata.parse(" dxb ")).isEqualTo(new Iata("DXB"));
        assertThatThrownBy(() -> Iata.parse(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Iata.parse("dubai")).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void countryCodeIsTwoUpperCaseLetters() {
        assertThat(new CountryCode("AE").code()).isEqualTo("AE");
        assertThatThrownBy(() -> new CountryCode("are")).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_country_code");
        assertThatThrownBy(() -> new CountryCode("ae")).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void countryCodeParseTrimsAndUpperCasesUserInput() {
        assertThat(CountryCode.parse(" ae ")).isEqualTo(new CountryCode("AE"));
        assertThatThrownBy(() -> CountryCode.parse(null)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_country_code");
        assertThatThrownBy(() -> CountryCode.parse("usa")).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_country_code");
    }

    @Test
    void coordinatesMustBeOnTheGlobe() {
        assertThat(new Coordinates(-90, 180)).isNotNull();
        assertThatThrownBy(() -> new Coordinates(90.1, 0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_coordinates");
        assertThatThrownBy(() -> new Coordinates(0, -180.5)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Coordinates(Double.NaN, 0)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void airportHoldsItsReferenceData() {
        Airport airport = dxb(4447);
        assertThat(airport.iata().code()).isEqualTo("DXB");
        assertThat(airport.city()).isEqualTo("Dubai");
        assertThat(airport.countryCode()).isEqualTo(new CountryCode("AE"));
        assertThat(airport.country().name()).isEqualTo("United Arab Emirates");
        assertThat(airport.location().latitude()).isEqualTo(25.2528);
        assertThat(airport.runwayMeters()).isEqualTo(4447);
        assertThat(airport.annualPassengers()).isEqualTo(new AnnualPassengers(92_000_000));
    }

    @Test
    void airportsAreEqualByIata() {
        assertThat(dxb(4447)).isEqualTo(dxb(4000)).hasSameHashCodeAs(dxb(4000));
    }

    @Test
    void airportInvariants() {
        assertThatThrownBy(() -> dxb(0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_airport");
        assertThatThrownBy(() -> dxb(Airport.MAX_RUNWAY_METERS + 1)).isInstanceOf(InvariantViolationException.class);
        AnnualPassengers pax = new AnnualPassengers(1);
        assertThatThrownBy(() -> Airport.of(new Iata("DXB"), " ", "Dubai", WorldTestData.AE,
                new Coordinates(0, 0), 4000, pax)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Airport.of(new Iata("DXB"), "Dubai", "x".repeat(101), WorldTestData.AE,
                new Coordinates(0, 0), 4000, pax)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Airport.of(null, "Dubai", "Dubai", WorldTestData.AE,
                new Coordinates(0, 0), 4000, pax)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Airport.of(new Iata("DXB"), "Dubai", "Dubai", null,
                new Coordinates(0, 0), 4000, pax)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_airport");
        assertThatThrownBy(() -> Airport.of(new Iata("DXB"), "Dubai", "Dubai", WorldTestData.AE,
                new Coordinates(0, 0), 4000, null)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_airport");
    }
}
